import { cookies } from "next/headers";
import { ACCESS_COOKIE, REFRESH_COOKIE, applyCookies, tokenCookies } from "@/lib/auth/cookies";
import { refreshTokens } from "@/lib/auth/refresh";
import { forwardWithRefresh } from "@/lib/bff/proxy-core";
import { apiBaseUrl } from "@/lib/env";
import { toApiError } from "@/lib/api/errors";

/**
 * Server-side API access for server components, route handlers and server actions.
 * Always `cache: "no-store"` (private data). Uses the same refresh-once logic as the
 * BFF proxy. src/proxy.ts refreshes stale tokens before rendering; if a refresh
 * still happens here, cookies are persisted when the context allows it (route
 * handlers / server actions). Server components cannot set cookies, so there the
 * rotated tokens are used only for this render — the next navigation passes
 * through src/proxy.ts, which re-refreshes and persists.
 */
export async function serverApi<T>(path: string, init?: { method?: string; body?: unknown }): Promise<T> {
  const store = await cookies();
  const baseUrl = apiBaseUrl();
  const [p, q] = path.replace(/^\/+/, "").split("?");
  const headers = new Headers({ Accept: "application/json" });
  let body: ArrayBuffer | null = null;
  if (init?.body !== undefined) {
    headers.set("Content-Type", "application/json");
    body = new TextEncoder().encode(JSON.stringify(init.body)).buffer as ArrayBuffer;
  }

  const result = await forwardWithRefresh(
    {
      path: p,
      search: q ? `?${q}` : "",
      method: init?.method ?? "GET",
      headers,
      body,
      accessToken: store.get(ACCESS_COOKIE)?.value,
      refreshToken: store.get(REFRESH_COOKIE)?.value,
    },
    { baseUrl, fetch, refresh: (rt) => refreshTokens(baseUrl, rt) },
  );

  if (result.newTokens) {
    try {
      applyCookies(store, tokenCookies(result.newTokens));
    } catch {
      // Not allowed in server components; see note above.
    }
  }

  const res = result.response;
  if (!res.ok) throw await toApiError(res);
  if (res.status === 204) return undefined as T;
  const json = (await res.json()) as { data: T };
  return json.data;
}
