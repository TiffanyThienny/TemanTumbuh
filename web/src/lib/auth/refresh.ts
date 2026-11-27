import type { Tokens } from "@/lib/api/types";

type FetchLike = typeof fetch;

interface Entry {
  promise: Promise<Tokens | null>;
  settledAt?: number;
}

// The backend rotates refresh tokens and revokes the whole family on reuse.
// Concurrent requests that all hit TOKEN_EXPIRED must therefore share a single
// refresh call. Results are kept for a short grace window so late arrivals with
// the old cookie reuse the new tokens instead of replaying the revoked one.
// Limitation: in-process only. Multiple Next.js instances need sticky sessions
// or a shared store.
const GRACE_MS = 15_000;
const globalStore = globalThis as unknown as { __ttRefreshInflight?: Map<string, Entry> };
const inflight: Map<string, Entry> = (globalStore.__ttRefreshInflight ??= new Map());

function prune(now: number) {
  for (const [k, v] of inflight) {
    if (v.settledAt !== undefined && now - v.settledAt > GRACE_MS) inflight.delete(k);
  }
}

async function callRefresh(baseUrl: string, refreshToken: string, fetchImpl: FetchLike): Promise<Tokens | null> {
  try {
    const res = await fetchImpl(`${baseUrl}/api/v1/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ refresh_token: refreshToken }),
      cache: "no-store",
    });
    if (!res.ok) return null;
    const json = (await res.json()) as { data?: { tokens?: Tokens } };
    const tokens = json?.data?.tokens;
    if (!tokens?.access_token || !tokens?.refresh_token) return null;
    return tokens;
  } catch {
    return null;
  }
}

export function refreshTokens(baseUrl: string, refreshToken: string, fetchImpl: FetchLike = fetch): Promise<Tokens | null> {
  const now = Date.now();
  prune(now);
  const existing = inflight.get(refreshToken);
  if (existing) return existing.promise;
  const entry: Entry = {
    promise: callRefresh(baseUrl, refreshToken, fetchImpl).then((t) => {
      entry.settledAt = Date.now();
      return t;
    }),
  };
  inflight.set(refreshToken, entry);
  return entry.promise;
}

/** Test helper. */
export function __resetRefreshCache() {
  inflight.clear();
}
