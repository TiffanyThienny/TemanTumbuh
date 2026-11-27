# ADR 0014: Access model — free trial, per-chapter purchase, bundles, monthly subscription

Status: accepted (2026-11-20, human decision 5 and answers Q1–Q8 in TT-018). **Revision R1 (2026-11-20, bundle versioning §4a and price formula §5) accepted by the human the same day, with the `P_R` cap correction** (`F = min(P_R, max(B − P_O, L, 1000))`). Nothing is implemented yet. **Target state; implementation pending** (TT-018 Phase 2a/2b; age groups coordinated with TT-008). Extends ADR 0010 (purchase options). ADR 0003 (Midtrans and the payment state machine) is unchanged and applies to every paid order below. ADR 0011 (age groups) is used as decided there.

## Context
- The human decided four kinds of access: free trial, per-chapter purchase, bundles (collection, category, whole library) and the monthly subscription.
- Today (`backend/migrations/0001_init.up.sql`):
  - `entitlements` has `UNIQUE(parent_id, material_id)` and `order_id NOT NULL`: a material has at most one access source;
  - price 0 means "subscription only" (`checkPrice`, `backend/internal/app/materials.go:370`); free access does not exist;
  - an order has one type and one item; `commissions.order_id` is unique (one teacher per order);
  - materials have no chapter or collection grouping; a material's category must be a `MARKETPLACE` category (`materials.go:360`).
- In-app learning content (`learning_contents`, `LEARNING` categories: numbers, letters, vocabulary, objects) is served without any entitlement check and is free for every Parent.

## Decision

### 1. Scope: Marketplace only (Q1)
- A **chapter (bab)** is one Marketplace material made by a teacher. Chapters can be grouped into an ordered **collection**.
- In-app learning content stays free. Nothing in this ADR touches `learning_contents`, `LEARNING` categories or `/learning/*`. Bundles, collections and the access function apply only to `materials` (always in `MARKETPLACE` categories).

### 2. Material offer types (Q5, Q6)
Each material has exactly one offer type, derived from its fields:

| Offer type | Rule | Access |
|---|---|---|
| Free Trial | `is_trial = true`, `price = 0`, `subscription_eligible = false` | any logged-in Parent; no order, payment or entitlement |
| Subscription Only | `is_trial = false`, `price = 0`, `subscription_eligible = true` (existing rule) | active subscription only |
| Paid Individual | `price ≥ 1000`, `subscription_eligible = false` | entitlement (chapter or bundle purchase) |
| Paid + Subscription Eligible | `price ≥ 1000`, `subscription_eligible = true` | entitlement, or active subscription |

- **Bundle** is not a material field: it is a separate product (§4) that grants entitlements.
- A price of 0 is never treated as trial by itself.
- Trial: the teacher requests it when submitting the material; the Admin approves or rejects the submission in the normal moderation (Q5). An approved trial material has price 0. A trial material never unlocks any other material, chapter, collection or bundle.

### 3. Collections (Q2)
- A teacher creates a collection of **their own** approved materials, in order. A material belongs to at most one collection.
- The teacher may propose a collection bundle price. The collection and its bundle price are published only after Admin approval. Admin decisions are written to `administrative_audit_logs`.
- The collection page always shows the current chapters for individual purchase. What is sold **as a bundle** is a bundle version (§4a): adding a chapter to the collection does not change any approved version; it starts a new version draft.

### 4. Bundles (Q2, Q3)
- Scopes: `COLLECTION` (proposed by the teacher, approved by the Admin), `CATEGORY` (one `MARKETPLACE` category) and `ALL` (whole Marketplace). `CATEGORY` and `ALL` bundles are created and priced by the Admin.
- A bundle is the product identity (scope, title). Its content and price live in **versions** (§4a). Bundle price `B ≥ 1000` (Midtrans minimum, ADR 0003) belongs to a version.
- Only materials with a price ≥ 1000 can be part of a version. Trial and subscription-only materials (price 0) never are, because they have no purchase price to allocate.
- Payment grants exactly the materials of the purchased version that the Parent did not own yet. A bundle never grants anything outside that version.

### 4a. Bundle versions (R1)
1. **Versions.** Every published bundle has numbered versions (v1, v2, …). A version is a snapshot of its materials (material, title, teacher, list price `p_i`, position) and of its price `B`, frozen when the Admin approves it.
2. **Lifecycle.** `DRAFT` → `PENDING` (submitted) → `APPROVED` (the current, sellable version) → `SUPERSEDED` (when the next version is approved), or `REJECTED`. There is at most one `APPROVED` and at most one `PENDING` version per bundle. Approving v(n+1) supersedes v(n) in the same transaction.
3. **What creates a new version.** Adding or removing a material, or changing `B`, needs a new version and Admin approval:
   - for `COLLECTION` bundles, the teacher creates it (for example after adding Bab 5) and proposes `B`;
   - for `CATEGORY` and `ALL` bundles, the Admin creates it; new materials in a category do **not** enter the bundle until a version that includes them is approved.
   - Reordering positions alone does not create a version.
   - A later change of a material's own price does not change any version: versions keep their frozen `p_i`; the new price applies to individual purchases and to the next version.
4. **What is sold.** Only the current `APPROVED` version. The previous version remains sellable until its successor is approved, so the bundle is never offline just because a draft exists.
5. **Availability (decided).** The current version is sellable only while every material in it is `APPROVED` and its teacher is `ACTIVE`. If one becomes unavailable (unpublished, Admin suspension, teacher suspended), the bundle is shown as "Sedang diperbarui" and cannot be bought until the Admin approves a new version, either without that material or after it is restored. Buyers of this or any earlier version keep their access exactly as their purchase snapshot says.
6. **Immutability.** Items and `B` of a version are never changed after it leaves `DRAFT`. Approved or superseded versions are never deleted. Orders reference the exact version they bought.
7. **Buyers of older versions** keep exactly what they paid for. They do not get new materials automatically. They can buy the latest version, priced by §5, or buy new chapters individually.
8. **Promotions (deferred, decided).** An Admin-approved promotion may later lower the floor `L` of §5 for one version during a time window; the cap `P_R` still applies. Not built in Phase 2; no table in migration 0002. A later migration adds it if promotions are wanted.

### 5. Price formula (Q4) — computed only by the backend
For a Parent and the current version `v` of a bundle, at order creation:
- `S` = materials of `v`, each with its frozen version price `p_i`; `B` = the price of `v`.
- `O` = materials in `S` the Parent **owns permanently** (a non-revoked entitlement from any source: individual purchase, or any earlier version of this or another bundle). Subscription access does not count as ownership.
- `R` = `S \ O`. If `R` is empty, the order is refused (`ALREADY_OWNED`).
- `P_O = Σ p_i over O` (deduction, at `v`'s prices).
- `L = min p_i over R` (the cheapest material still to be bought), or a future Admin-approved promotional floor (§4a.8, not built in Phase 2).
- `P_R = Σ p_i over R` (what the remaining materials cost one by one, at `v`'s prices).
- **Final price (R1, accepted)**:

  `F = min(P_R, max(B − P_O, L, 1000))`

Properties:
- `L ≤ P_R` (the cheapest remaining material is part of `P_R`), so **`L ≤ F ≤ P_R`** always: never cheaper than the cheapest material still to be bought, never dearer than buying all remaining materials one by one.
- `F ≥ 1000` always, because every version item costs at least 1000. The `1000` term only matters if a future promotional floor below 1000 were set (Midtrans minimum).
- Deciding term, stored as `decided_by`, evaluated in this order: `CAP` when `max(B − P_O, L, 1000) > P_R` (then `F = P_R`); otherwise `FLOOR` when `max(L, 1000) > B − P_O` (then `F = L`); otherwise `DEDUCTION` (then `F = B − P_O`).
- The cap binds only when `B − P_O > P_R`, i.e. when `B > Σ p_i over S` (the version price is above the sum of its items, for any ownership), or when the floor exceeds `P_R` (impossible, since `L ≤ P_R`). In practice it protects Parents from a version priced above its contents. *(Recommendation, no decision needed now: version approval warns the Admin when `B ≥ Σ p_i`, because such a version never gives a discount.)*
- When exactly one material remains, `L = P_R = p`, so `F = p`: the last material costs exactly its own version price.
- When `F = P_R`, the allocation of §6 gives every material exactly its `p_i` (no rounding remainder).

R1 replaces the floor of Q4 (`max(B − P_O, 1000)`) by the cheapest remaining material (human rule 6) and adds the `P_R` cap (human correction, 2026-11-20). Q4's deduction and "refuse when everything is owned" are unchanged. OP-1 is resolved by R1.

Edge cases:
- **Everything owned** (`R` empty): refused with `ALREADY_OWNED`, before any order exists.
- **`P_O ≥ B`.** `B − P_O ≤ 0`, so `F = L` (or `P_R`, if only one material remains, which is the same). Example: version price 25.000, the Parent owns Bab 2 (15.000) and Bab 4 (18.000); `R` = {Bab 3}; `F` = min(15.000, max(−8.000, 15.000, 1.000)) = 15.000.
- Worked examples for each case of the formula: §7 (h)–(k).

**Quote and transparency.** `GET /bundles/{id}/quote` (Parent only, nothing is stored) returns:
- the version number and every material in it, marked as **to be granted** or **already owned** (with its deducted version price); materials of the collection or category that are not in this version (trial, subscription only, newer than the version) are listed separately as **not included**, with the reason;
- `B`, `P_O`, `L`, `P_R`, `F`, and which term decided `F` (`DEDUCTION`, `FLOOR` or `CAP`), plus the saving against buying the remaining materials one by one (`P_R − F`, which may be 0).

The app shows all of this before checkout. `POST /orders` with `type=BUNDLE` takes `bundle_version_id`, recomputes everything on the server and accepts an optional `expected_total` (the `F` the Parent saw). If the version is no longer the current one, or the recomputed `F` differs (ownership changed), the order is refused with `409 PRICE_CHANGED` and a fresh quote, so a Parent is never charged an amount they were not shown. `expected_total` is only compared, never used as the price. The client never sends a price that the server uses. The computed `B`, `P_O`, `L`, `F` and the deciding term are stored with the order item (`order_bundle_pricing`).

**OP-1** (new chapter after a bundle purchase priced at Rp1.000) is resolved by R1: see §7 example (g).

### 6. Revenue allocation and commission (Q3)
The paid amount `F` is split over `R` in proportion to list prices (integer rupiah):
- `P_R = Σ p_i over R`.
- Base allocation `a_i = floor(F × p_i / P_R)`.
- Remainder `r = F − Σ a_i` (0 ≤ r < |R|): add 1 rupiah to the `r` materials with the largest fractional part of `F × p_i / P_R`; ties by lowest material ID.
- Then `Σ a_i = F` exactly. Owned materials (`O`) get no allocation.

Commission per material, with the platform rate `rate_bps` read at fulfilment, exactly as today (`earnCommission`, `commerce.go:536`):
- `commission_i = floor(a_i × rate_bps / 10000)`, `net_i = a_i − commission_i` (the teacher of material `i`).
- Then `Σ (commission_i + net_i) = F`. One commission row per allocated material; a material with `a_i = 0` gets no commission row.

A bundle's revenue therefore goes to each teacher in proportion to their materials' list prices, never all to one teacher.

**Commission storage (several commissions per order).** Today `commissions.order_id` is `UNIQUE` (`0001_init.up.sql:348`), so one order can have only one commission. Migration `0002_access_model` changes this explicitly:
- **Drop** the unique constraint on `commissions.order_id`. The PostgreSQL default name is `commissions_order_id_key`; the migration looks the real name up in `pg_constraint` instead of assuming it.
- **Add** `material_id uuid NULL → materials` and `bundle_scope_id uuid NULL → order_bundle_scope`.
- **Add** a partial unique index on `(order_id) WHERE bundle_scope_id IS NULL`. This keeps today's rule (one commission per chapter or consultation order) for all non-bundle orders, legacy rows included.
- **Add** a unique index on `(bundle_scope_id) WHERE bundle_scope_id IS NOT NULL`: one commission per material per bundle order.
- **Add** a plain index on `(order_id)` for refund lookups.
- **CHECK:** `(source_type = 'BUNDLE') = (bundle_scope_id IS NOT NULL)`, and `source_type <> 'BUNDLE' OR material_id IS NOT NULL`. `source_type` allows `BUNDLE`.
- **Traceability.** Every commission leads to:
  - its order (`order_id`),
  - its teacher (`teacher_id`),
  - its material (`material_id`, filled for every new chapter or bundle commission; legacy rows keep `NULL` and are traced through `order_items.material_id`, with no backfill),
  - for bundles, the snapshot row (`bundle_scope_id`, which holds the list price, allocation and title).
- **Idempotency.** Fulfilment runs only on the `PENDING → PAID` transition. Commission inserts use `ON CONFLICT … DO NOTHING` on the matching partial unique index (`(order_id) WHERE bundle_scope_id IS NULL` for chapter orders, `(bundle_scope_id) WHERE bundle_scope_id IS NOT NULL` for bundle rows). A replayed webhook or a concurrent refresh-status cannot add a second row.
- **Refund safety.** Voiding is by `order_id`, so it covers every row of the refunded order and no row of any other order. The "already paid out" check, which leads to manual adjustment, also covers every row of the order.
- **Consistency.** For each paid bundle order, `Σ allocated_amount` over its snapshot rows = `orders.total_amount` = `F`. Over its commission rows, `Σ gross_amount` = `F` and `Σ (commission_amount + net_amount)` = `F`. Rows with `a_i = 0` have no commission. The database checks each row (existing `commission_amount + net_amount = gross_amount`); the cross-row sums are guaranteed by the allocation code and checked by tests.
- **Code that must follow.** The teacher dashboard counts sales with `source_type='MATERIAL'` (`backend/internal/app/admin.go:27`). It must also count `BUNDLE` rows, and the earnings list shows the source type.

### 7. Worked examples (rate 2000 bps = 20 %, today's default)
Prices are illustrations, not business prices.

**(a) Individual chapter.** "Bab 2 — Angka 6–10", Rp15.000. Order total 15.000. Commission 3.000; teacher net 12.000.

**(b) Collection bundle, nothing owned.** Collection A: Bab 1 trial (not in the bundle), Bab 2 15.000, Bab 3 15.000, Bab 4 18.000. `B` = 40.000, `P_O` = 0, `F` = 40.000, `P_R` = 48.000.

| Chapter | p_i | a_i | Commission | Teacher net |
|---|---|---|---|---|
| Bab 2 | 15.000 | 12.500 | 2.500 | 10.000 |
| Bab 3 | 15.000 | 12.500 | 2.500 | 10.000 |
| Bab 4 | 18.000 | 15.000 | 3.000 | 12.000 |
| **Total** | 48.000 | **40.000** | 8.000 | 32.000 |

**(c) Same bundle, Bab 2 already owned.** `P_O` = 15.000, `F` = max(40.000 − 15.000, 1.000) = 25.000, `R` = {Bab 3, Bab 4}, `P_R` = 33.000.
- Exact shares: Bab 3 = 25.000 × 15.000 / 33.000 = 11.363,64; Bab 4 = 25.000 × 18.000 / 33.000 = 13.636,36.
- Floors 11.363 + 13.636 = 24.999; remainder 1 goes to Bab 3 (larger fraction .64).

| Chapter | a_i | Commission | Teacher net |
|---|---|---|---|
| Bab 3 | 11.364 | 2.272 | 9.092 |
| Bab 4 | 13.636 | 2.727 | 10.909 |
| **Total** | **25.000** | 4.999 | 20.001 |

Bab 2 keeps its existing entitlement and gets no new row. If Bab 2, 3 and 4 were all owned, the order is refused. If `B − P_O` were below 1.000, `F` would be 1.000.

**(d) Multi-teacher bundle.** An `ALL` bundle whose snapshot has three materials: Bu Sari "Bab 2" 15.000, Pak Budi "Chapter 2" 10.000, Pak Budi "Video" 25.000. `B` = 35.000, nothing owned, `P_R` = 50.000.

| Material | Teacher | a_i | Commission | Teacher net |
|---|---|---|---|---|
| Bab 2 | Bu Sari | 10.500 | 2.100 | 8.400 |
| Chapter 2 | Pak Budi | 7.000 | 1.400 | 5.600 |
| Video | Pak Budi | 17.500 | 3.500 | 14.000 |
| **Total** | | **35.000** | **7.000** | **28.000** (Bu Sari 8.400, Pak Budi 19.600) |

Examples (b)–(d) give the same result under R1 with the cap: in each, `L ≤ B − P_O ≤ P_R` (b: 15.000 ≤ 40.000 ≤ 48.000; c: 15.000 ≤ 25.000 ≤ 33.000; d: 10.000 ≤ 35.000 ≤ 50.000), so `F = B − P_O`.

**Versioned examples (R1).** Collection A, bundle versions:
- **v1** (approved first): Bab 2 15.000, Bab 3 15.000, Bab 4 18.000; `B` = 40.000.
- **v2** (approved after the teacher added Bab 5): Bab 2 15.000, Bab 3 15.000, Bab 4 18.000, Bab 5 20.000; `B` = 55.000 (teacher's proposal, approved by the Admin). Once v2 is approved, v1 is `SUPERSEDED` and only v2 is sold.

**(e) Parent owns nothing, buys v2.** `P_O` = 0, `L` = 15.000, `F` = max(55.000, 15.000, 1.000) = **55.000** (buying all four individually would cost 68.000). `P_R` = 68.000.

| Chapter | p_i | Exact share | a_i | Commission | Teacher net |
|---|---|---|---|---|---|
| Bab 2 | 15.000 | 12.132,35 | 12.132 | 2.426 | 9.706 |
| Bab 3 | 15.000 | 12.132,35 | 12.132 | 2.426 | 9.706 |
| Bab 4 | 18.000 | 14.558,82 | 14.559 (+1) | 2.911 | 11.648 |
| Bab 5 | 20.000 | 16.176,47 | 16.177 (+1) | 3.235 | 12.942 |
| **Total** | 68.000 | | **55.000** | 10.998 | 44.002 |

The floors add up to 54.998; the remainder of 2 goes to Bab 4 (.82) and Bab 5 (.47). Entitlements: four rows with source `BUNDLE`, linked to the v2 order.

**(f) Parent owns part of the collection (Bab 2 and Bab 3, bought individually earlier), buys v2.** `P_O` = 30.000, `R` = {Bab 4, Bab 5}, `L` = 18.000, `B − P_O` = 25.000, so `F` = max(25.000, 18.000, 1.000) = **25.000** (individually 38.000). `P_R` = 38.000.

| Chapter | Exact share | a_i | Commission | Teacher net |
|---|---|---|---|---|
| Bab 4 | 11.842,11 | 11.842 | 2.368 | 9.474 |
| Bab 5 | 13.157,89 | 13.158 (+1) | 2.631 | 10.527 |
| **Total** | | **25.000** | 4.999 | 20.001 |

Bab 2 and Bab 3 keep their earlier entitlements; no new rows for them.

**(g) Parent owns everything from v1 (bought bundle v1 for 40.000), buys v2 for the new Bab 5.** `P_O` = 15.000 + 15.000 + 18.000 = 48.000 (v2 prices), `R` = {Bab 5}, `L` = 20.000, `B − P_O` = 7.000, so `F` = max(7.000, 20.000, 1.000) = **20.000**, the same as buying Bab 5 alone. Allocation 20.000 to Bab 5: commission 4.000, teacher net 16.000. Under the Q4 floor without versioning (§5 before R1) the same Parent would have paid 7.000 here, or 1.000 if v2 had kept `B` = 40.000. With an Admin-approved promotional floor of, say, 10.000 (not built in Phase 2), `F` would be max(7.000, 10.000) = 10.000.

Examples (e)–(g) are unchanged by the cap: (e) min(68.000, 55.000) = 55.000; (f) min(38.000, 25.000) = 25.000; (g) min(20.000, 20.000) = 20.000.

**Formula cases (R1 with cap).** `F = min(P_R, max(B − P_O, L, 1.000))`.

**(h) `B − P_O` greater than `P_R` → `CAP`.** This needs a version priced above its contents. Hypothetical v3 of collection A with the same four chapters (15.000, 15.000, 18.000, 20.000; sum 68.000) and `B` = 70.000; the Parent owns Bab 2. `P_O` = 15.000, `B − P_O` = 55.000, `R` = {Bab 3, 4, 5}, `L` = 15.000, `P_R` = 53.000. `F` = min(53.000, max(55.000, 15.000, 1.000)) = **53.000**, exactly the individual prices; each chapter gets its own price:

| Chapter | a_i | Commission | Teacher net |
|---|---|---|---|
| Bab 3 | 15.000 | 3.000 | 12.000 |
| Bab 4 | 18.000 | 3.600 | 14.400 |
| Bab 5 | 20.000 | 4.000 | 16.000 |
| **Total** | **53.000** | 10.600 | 42.400 |

Without the cap the Parent would have paid 55.000, which is 2.000 more than buying the three chapters one by one.

**(i) `B − P_O` smaller than `L` → `FLOOR`.** A version with a deep discount: Bab 2 15.000, Bab 3 15.000, Bab 4 18.000 (sum 48.000), `B` = 25.000; the Parent owns Bab 4. `P_O` = 18.000, `B − P_O` = 7.000, `R` = {Bab 2, Bab 3}, `L` = 15.000, `P_R` = 30.000. `F` = min(30.000, max(7.000, 15.000, 1.000)) = **15.000**. Allocation 15.000 × 15.000 / 30.000 = 7.500 each: commission 1.500 each, teacher net 6.000 each (total commission 3.000, net 12.000). Without the floor the Parent would have paid 7.000 for two chapters listed at 30.000.

**(j) `B − P_O` between `L` and `P_R` → `DEDUCTION`.** Version v2 (15.000, 15.000, 18.000, 20.000; `B` = 55.000); the Parent owns Bab 2 and Bab 3. `B − P_O` = 25.000, `L` = 18.000, `P_R` = 38.000. `F` = min(38.000, max(25.000, 18.000, 1.000)) = **25.000** (saving 13.000). Allocation as in (f): Bab 4 11.842, Bab 5 13.158 (exact shares 11.842,11 and 13.157,89; the 1 rupiah remainder goes to Bab 5); commission 2.368 + 2.631 = 4.999; teacher net 9.474 + 10.527 = 20.001; total 25.000.

**(k) One material left.** Version v2; the Parent owns Bab 2, 3 and 4 (for example through v1). `R` = {Bab 5}, `L` = `P_R` = 20.000, `B − P_O` = 55.000 − 48.000 = 7.000. `F` = min(20.000, max(7.000, 20.000, 1.000)) = **20.000** (`FLOOR`; it equals the cap). Commission 4.000, teacher net 16.000. The quote states that the bundle costs the same as buying Bab 5 alone.

All examples: `Σ a_i = F`, `Σ (commission + net) = F`, and `L ≤ F ≤ P_R`.

### 7a. How versions, price, commission, refund and entitlement relate (R1)
| Concept | Lives in | Fixed when | Used for |
|---|---|---|---|
| Bundle version (items, `p_i`, `B`) | `bundle_versions`, `bundle_version_items` | Admin approval | What can be sold; deduction and allocation weights |
| Parent's pricing (`B`, `P_O`, `L`, `P_R`, `F`, deciding term) | `order_bundle_pricing` | Order creation | The amount charged (`orders.total_amount` = Midtrans gross amount = `F`) |
| Parent's snapshot (per material: owned before or to be granted, `a_i`) | `order_bundle_scope` | Order creation | Which entitlements to grant; how much each teacher earns |
| Entitlements | `entitlements` (`source = BUNDLE`, `order_id`, `order_item_id`) | Verified `PAID` (ADR 0003) | Access; one row per granted material per order |
| Commissions | `commissions` (`bundle_scope_id`, `material_id`, `teacher_id`) | Verified `PAID` | Teacher earnings: `a_i` split into commission and net |
| Refund | `refunds` (full order) | Admin approval | Revokes that order's entitlements and voids that order's commissions only; the version, other orders and other versions are untouched; the Parent's next quote recomputes `O` without the refunded materials |

The chain for one purchase is version → order (pricing + snapshot) → payment verified → entitlements and commissions. Every arrow points to a row that is never rewritten: a later version, price change or refund adds new rows or changes statuses, but never edits a version, a pricing row or a snapshot row.

### 8. Entitlements and access
- Entitlements become **multi-source**: `source` (`PURCHASE` for a chapter order, `BUNDLE` for a bundle order) and `order_item_id`; uniqueness is `(parent_id, material_id, order_id)`. A Parent may hold several rows for one material.
- **One backend access function** decides, in this order: the owning teacher; an Admin; a trial material (`APPROVED`, `is_trial`) for a logged-in Parent; any non-revoked entitlement; an active subscription (`ends_at > now()`) for an `APPROVED`, `subscription_eligible` material. Every content endpoint (download, files, protected previews) uses it; clients render the server's `access` object only.
- **Payment states (ADR 0003).** Only the transition to `PAID`, after a verified webhook or server-side status check, grants anything. `PENDING`, `FAILED`, `EXPIRED` and `CANCELLED` grant nothing. Creating an order or opening checkout grants nothing.
- **Idempotency.** Fulfilment runs once per `PENDING → PAID` transition (monotonic state machine); inserts use `ON CONFLICT DO NOTHING` on the entitlement key and on the commission key, so a repeated webhook creates no second grant or commission.
- **Owned materials are not granted again (K9, 2026-11-21).** A material owned when the bundle order is created (`owned_before = true`, allocation 0) gets no entitlement row from that bundle. If the Parent later refunds the order that granted it, access to that material ends, because the bundle did not pay for it.
- **Late payment exception.** Late settlement is allowed (`FAILED`/`EXPIRED`/`CANCELLED` → `PAID`, `backend/internal/payment/payment.go:117`). If a bundle order is paid after one of its `owned_before = false` materials became owned through another order, fulfilment still grants it (it was paid for), so the material has two active sources; each refund revokes only its own order's rows.
- **History.** Entitlement rows are never deleted or overwritten; a repurchase after a refund inserts a new row. Revocation sets `revoked_at` and `revoked_refund_id` (new nullable column → `refunds`, migration 0004).
- **Overlapping orders.** While a Parent has a `PENDING` order whose items overlap a new order (chapter vs bundle, or two bundles), the new order is refused with `PENDING_ORDER_CONFLICT`. The Parent pays or cancels the pending order first; the next quote then deducts what was granted. A pending order for the **same** chapter or bundle is reused, as today. If a chapter order is still paid for a material that became owned meanwhile, the existing rule applies: that chapter order is refunded in full (`fulfilMaterial`).
- **Sales count.** `materials.sales_count` increases by 1 for each material actually granted by a paid order (chapter or bundle). No other counter is shown as sales.

### 9. Subscription (ADR 0010, unchanged)
Monthly plan, manual repurchase, access only while active and only to `APPROVED` + `subscription_eligible` materials. Expiry ends only subscription-derived access. Entitlements from chapters and bundles are permanent and never touched by subscription expiry. Subscription revenue is not shared with teachers (unchanged).

### 10. Refunds (Q8)
Unchanged policy: Admin-approved, full order, no partial refunds. A refund revokes only the entitlements with that `order_id` and voids that order's commissions (`PENDING`/`EARNED`); commissions already paid out are flagged for manual adjustment, as today. Access from other orders, from trial or from an active subscription is unaffected.

### 11. Catalog changes after an order exists
**Snapshot immutability.** `order_bundle_scope` rows are written once, when the order is created, and never updated (no update path exists; tests check it). Each row stores the material, its title at that moment, its teacher, its list price, whether it was already owned, and its allocation. `orders.total_amount`, `order_items.unit_price` and the Midtrans `item_details` all hold `F`. A paid order therefore stays traceable whatever happens to the catalog later. Bundles, collections and materials that appear in any order cannot be hard-deleted: the foreign keys from `order_items`, `order_bundle_scope` and `entitlements` have no cascade. Only unpublishing is possible.

Behaviour per event (materials have no `SUSPENDED` status; an Admin suspension of a material is the existing unpublish to `UNPUBLISHED`):

| Event | Paid orders and existing entitlements | Pending orders | New quotes and orders |
|---|---|---|---|
| Teacher deletes a material | Not possible once it is in any order: only `DRAFT` materials can be deleted (`materials.go:515`), and the database refuses deletion when transactions exist (`materials.go:527`). A draft is never in a snapshot | — | — |
| Material `REJECTED` (only possible from `PENDING`, i.e. while not published) | Unchanged | Not in any snapshot taken while it was not `APPROVED` | Excluded; the collection shows it as unavailable |
| Material `UNPUBLISHED` (by the teacher, or Admin suspension) | Unchanged; entitlement holders keep download access (existing rule: entitlements do not depend on material status). Subscription access to it stops (needs `APPROVED`) | Can still be paid; fulfilment grants the stored snapshot, as the single-material flow does today | Excluded from the scope; the quote lists it as "not available" |
| Teacher account suspended | Unchanged; download access stays (the download check does not depend on the teacher's status); commissions already earned stay, and payouts remain an Admin decision as today | Can still be paid; the commission rows are created as in the snapshot | The teacher's materials are excluded (the catalog and pricing already require an `ACTIVE` teacher); a multi-teacher bundle quotes only the rest |
| Material price changed (only via unpublish → edit → review → approve) | Unchanged: snapshots keep their `list_price` | Keep their `F` | Use the new price |
| New chapter added to a collection | Not added to earlier versions or snapshots; earlier buyers do not get it automatically | Unchanged | The current version is still sold without it; the chapter is in the bundle only once a new version is approved (§4a), priced by §5 (example g) |
| Material in the current version becomes unavailable (unpublished, Admin suspension, teacher suspended) | Unchanged | Can still be paid at their stored `F` | The bundle shows "sedang diperbarui" and cannot be bought until a new version is approved (§4a.5, proposed) |
| New bundle version approved | Unchanged | Orders for the old version can still be paid at their stored `F` until they expire | Only the new version |
| Bundle unpublished, or a version rejected | Unchanged | Can still be paid at their stored `F` until they expire | Not possible until a version is approved again |

### 12. Age groups (Q7)
Marketplace age filtering uses `age_groups` and `material_age_groups` exactly as ADR 0011 defines them; no other age field is added. The tables and their admin management are built once, coordinated with TT-008 (§ TT-018 Phase 2a).

## Reason
- Snapshots make the price shown, the price paid and the access granted the same list, and keep old orders stable when catalogs change.
- Multi-source entitlements make refunds precise and keep permanent ownership independent of subscriptions.
- Proportional allocation by list price is predictable for teachers, sums exactly to the payment, and reuses the existing commission rule.
- Excluding price-0 materials from bundles avoids allocating money to items that have no purchase price and keeps subscription-only content behind the subscription.

## Consequences
- Protected-contract change (schema, API, business rules). Needs `tt-reviewer` review and updates to backend, web, Android, contract fixtures and `docs/api/api.md`.
- Additive migration `0002_access_model` (see TT-018 §4). Existing rows are not rewritten. The backend applies migrations at startup, so the new code runs only against `temantumbuh_demo` until the human approves the main database. *Updated by ADR 0015 (TT-019):* the API no longer migrates at startup; migrations are applied explicitly per database with `seed migrate` after its safety gate. The `temantumbuh_demo`-only rule still applies until the human approves the main database.
- Rollback after multi-source rows exist requires restoring a database dump.
- A Parent who owns some chapters pays less for a bundle (`F`); when `B` is below the sum of the remaining chapters' prices, buying the bundle stays cheaper than buying them one by one, which the UI shows.
- `PENDING_ORDER_CONFLICT` and `PRICE_CHANGED` are new error codes.
- OP-1 is resolved by R1 (bundle versions, cheapest-remaining floor, remaining-total cap).
- R1 adds review work: every content or price change of a bundle needs an Admin-approved version, and a multi-teacher bundle pauses when any of its materials becomes unavailable.
- Midtrans `item_details` for a bundle is one line with amount `F`, so the gross amount still equals the order total.
- Rounding: commission is truncated (as today); the remainder goes to the teacher's net.
