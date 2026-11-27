# Web test results

Workspace: `web/` (Next.js 16.4.2, Vitest 5.0.5, jsdom, Testing Library). All commands run from `web/` on Windows PowerShell.

## Commands and results

| Command | Result |
|---|---|
| `npx vitest run` (same as `npm test`) | Exit 0. Test Files 7 passed (7). Tests 69 passed, 0 failed (69). |
| `npx tsc --noEmit` | Exit 0, no errors. |
| `npm run lint` (`eslint`) | Exit 0, no warnings or errors. |
| `$env:API_BASE_URL="http://localhost:8080"; npm run build` | Exit 0. Compiled successfully; TypeScript passed; 35 routes (4 static: `/`, `/_not-found`, `/login`, `/register`; 31 dynamic incl. 5 API route handlers) plus Proxy (Middleware). |

## Config changes

- `vitest.config.mts`: `__dirname` replaced with `import.meta.dirname`.
- `package.json`: `"test": "vitest run"`.
- No page or component behaviour changed; no source exports added.

## Test files

| File | Covers |
|---|---|
| `src/lib/validation/validation.test.ts` | Login, teacher register (password rules, confirmation, phone, terms, API body), material form (coercion, price bounds, enums), `validateFile`, availability rules (format, end ≤ start, weekday range, same-day overlap, back-to-back allowed). |
| `src/lib/auth/auth.test.ts` | `decideAccess` (TEACHER/ADMIN/PARENT/no role, `/`, `/login`, `/register`, lookalike prefix), `homeForRole`, `safeNextPath` (open-redirect guard), token → decision composition as in `src/proxy.ts`, `decodeJwtClaims` malformed inputs, `isAccessTokenStale`. |
| `src/lib/bff/proxy-core.test.ts` | Pass-through (200/403/500), header allow-list (no cookie forwarded), 401 TOKEN_EXPIRED → single refresh → retry with new bearer and new tokens returned, body re-sent on retry, refresh failure → `clearSession` with no loop, second 401 after refresh, no refresh token, revoked-token 401, pre-emptive refresh when access cookie missing, `isBlockedPath`. |
| `src/lib/status-format.test.ts` | `statusMeta` for material/payment/booking → Indonesian labels; unknown/empty fallbacks; `formatIDR` ("Rp 150.000"), numbers, bytes, bps, Asia/Jakarta dates/times, `jakartaLocalToUtcIso`. |
| `src/lib/api/client.test.ts` | `buildQuery`/`proxyUrl`, `apiList` with meta, without meta, and `data: null`; 401 → `window.location.assign("/api/auth/clear?reason=expired")` (not on `/login`); 403 no redirect; network error; `apiSend` 204; `resolveFileUrl`. |
| `src/components/notifications/notifications.test.tsx` | Bell: unread count from mocked `GET /api/proxy/notifications/unread-count`, accessible label with count, 99+ cap, badge hidden at 0, dropdown mark-all → `POST /api/proxy/notifications/read-all`. Center (inside `ToastProvider`): mark-all POSTs read-all, success toast, list reload; failure toast. |
| `src/components/ui/states.test.tsx` | `ErrorState` "Coba Lagi" calls retry; no button without handler; `LoadingState`, `EmptyState`, `AsyncView` (error+retry, stale data with banner, empty). |

## Not run

- Browser E2E against a live backend (login, route protection with real cookies, token refresh against the Go API, uploads, moderation flows). No E2E runner or running backend was used.
