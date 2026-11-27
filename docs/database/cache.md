# Redis cache design

Implementation: `backend/internal/platform/cache.go` (`Cache`, `Remember` cache-aside helper). Configuration: `REDIS_URL` (e.g. `redis://localhost:6379/0`). Empty → caching disabled.

## Rules

- Cache-aside: read cache → on miss load from PostgreSQL → store with TTL.
- Only public, non-personal, non-authoritative data. Private responses (orders, library, subscription, notifications, bookings, slots) are never cached and are served with `Cache-Control: no-store`.
- Redis errors are logged, counted (`/health/ready` → `cache_stats`), and treated as misses. `Set` returns its error; nothing reports a cache write that did not happen.
- Never used for: authentication, authorization (the principal is loaded from PostgreSQL per request), payment/order status, subscription validity, entitlements, booking availability/conflicts, refunds, payouts.
- Per-parent fields (`access` on materials) are computed from PostgreSQL after reading the shared cached page, so a cached page can never grant paid access.

## Keys and TTLs

| Key | Content | TTL | Invalidated by |
|---|---|---|---|
| `tt:v1:learning:categories` | active learning categories | 6 h | category create/update/delete |
| `tt:v1:learning:contents:<CODE>` | active contents per NUMBER/LETTER/VOCABULARY/OBJECT | 6 h | learning content create/update/delete, category changes |
| `tt:v1:categories:<TYPE>` | active categories by type | 6 h | category changes |
| `tt:v1:plans:active` | active subscription plans. **Target state (ADR 0010); implementation pending in TT-006.** Monthly plans only; disabling the annual plan must invalidate this key | 1 h | plan create/update |
| `tt:v1:catalog:<hash>` | approved material list page per query | 5 min | material approve/reject/unpublish/republish/featured/edit/file change, category changes, teacher profile/photo/status changes |
| `tt:v1:material:<id>` | approved material detail (without access) | 5 min | same as catalog |
| `tt:v1:teacher:<id>` | public teacher profile + services + rating | 10 min | profile/photo/name edit, verification decision, service changes, suspension, new review |
| `tt:v1:simulation:config` | simulation labels + flags. Gesture flag and gesture labels: **Deprecated (ADR 0008):** gesture simulation is being phased out; still implemented, do not use in new work | 10 min | label CRUD, settings update, learning content changes |

The simulation enabled flags are additionally re-read from PostgreSQL on every simulation request so an Admin switch-off applies immediately.

ADR references: [ADR 0008](../adr/0008-object-detection-only-ai.md) (gesture phase-out), [ADR 0010](../adr/0010-monthly-subscription-only.md) (monthly-only plans).

TTL rationale: reference data changes rarely and is invalidated explicitly, so long TTLs are safe; catalog pages include sales-based sorting and are kept short.

## Client caching

- Android: Room caches learning categories/contents (offline banner when shown); DataStore stores language and preferences only.
- Web: all private calls go through the BFF proxy with `cache: 'no-store'` and `Cache-Control: no-store`; no Next.js data cache is used for user data.

## Tests

`internal/platform/platform_test.go` (hit/miss, TTL expiry via miniredis fast-forward, prefix invalidation, Redis down → loader fallback and `Set` error) and `internal/app/materials_test.go` (catalog cached in Redis, invalidated on unpublish; learning content update visible after invalidation; API works with Redis disabled). Paid access after cache hits is covered in `commerce_test.go` (download checks always hit PostgreSQL).
