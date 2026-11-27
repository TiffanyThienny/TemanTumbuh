import type { Tokens } from "@/lib/api/types";

type FetchLike = typeof fetch;

export interface ForwardInput {
  /** Path below /api/v1, without leading slash, e.g. "teacher/materials". */
  path: string;
  /** Query string including leading "?" or empty. */
  search: string;
  method: string;
  headers: Headers;
  body: ArrayBuffer | null;
  accessToken?: string;
  refreshToken?: string;
}

export interface ForwardDeps {
  baseUrl: string;
  fetch: FetchLike;
  refresh: (refreshToken: string) => Promise<Tokens | null>;
}

export interface ForwardResult {
  response: Response;
  /** Set when tokens were rotated: the caller must write new cookies. */
  newTokens: Tokens | null;
  /** Set when the session is no longer valid: the caller must clear cookies. */
  clearSession: boolean;
}

/** Request headers forwarded to the backend. Cookies and hop-by-hop headers are never forwarded. */
const FORWARD_REQUEST_HEADERS = ["content-type", "accept", "accept-language", "range", "if-none-match"];
/** Response headers passed back to the browser. */
export const FORWARD_RESPONSE_HEADERS = [
  "content-type",
  "content-length",
  "content-disposition",
  "content-range",
  "accept-ranges",
  "etag",
  "retry-after",
  // Backend sets a sandbox CSP on streamed files so uploaded content cannot run in our origin.
  "content-security-policy",
  "cross-origin-resource-policy",
];

/** Backend paths that must never be reachable through the generic proxy. */
export function isBlockedPath(path: string): boolean {
  const p = path.replace(/^\/+/, "").toLowerCase();
  if (p.split("/").some((seg) => seg === ".." || seg === ".")) return true;
  return p === "auth" || p.startsWith("auth/") || p.startsWith("payments/");
}

export function unauthenticatedResponse(message = "Sesi berakhir. Silakan masuk kembali."): Response {
  return new Response(JSON.stringify({ error: { code: "UNAUTHENTICATED", message } }), {
    status: 401,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

async function readErrorCode(res: Response): Promise<string | null> {
  try {
    const json = (await res.clone().json()) as { error?: { code?: string } };
    return json?.error?.code ?? null;
  } catch {
    return null;
  }
}

/**
 * Forwards one request to the backend with the bearer token.
 * On 401 TOKEN_EXPIRED it refreshes once (rotating tokens) and retries once.
 * If refresh fails, the session is cleared and a 401 is returned.
 */
export async function forwardWithRefresh(input: ForwardInput, deps: ForwardDeps): Promise<ForwardResult> {
  const url = `${deps.baseUrl}/api/v1/${input.path.replace(/^\/+/, "")}${input.search}`;
  let access = input.accessToken;
  let newTokens: Tokens | null = null;
  let refreshed = false;

  const doRefresh = async (): Promise<boolean> => {
    refreshed = true;
    if (!input.refreshToken) return false;
    const t = await deps.refresh(input.refreshToken);
    if (!t) return false;
    newTokens = t;
    access = t.access_token;
    return true;
  };

  // Access cookie expired (and was dropped by the browser) but a refresh token exists.
  if (!access && input.refreshToken) {
    if (!(await doRefresh())) {
      return { response: unauthenticatedResponse(), newTokens: null, clearSession: true };
    }
  }

  const send = () => {
    const headers = new Headers();
    for (const name of FORWARD_REQUEST_HEADERS) {
      const v = input.headers.get(name);
      if (v) headers.set(name, v);
    }
    if (access) headers.set("Authorization", `Bearer ${access}`);
    const hasBody = input.body !== null && !["GET", "HEAD"].includes(input.method);
    return deps.fetch(url, {
      method: input.method,
      headers,
      body: hasBody ? input.body : undefined,
      cache: "no-store",
      redirect: "manual",
    });
  };

  let res = await send();

  if (res.status === 401) {
    const code = await readErrorCode(res);
    if (code === "TOKEN_EXPIRED" && !refreshed) {
      if (await doRefresh()) {
        res = await send();
        if (res.status === 401) {
          return { response: unauthenticatedResponse(), newTokens: null, clearSession: true };
        }
      } else {
        return { response: unauthenticatedResponse(), newTokens: null, clearSession: true };
      }
    } else if (access) {
      // Invalid/revoked token (e.g. password changed, token version bumped).
      return { response: res, newTokens: null, clearSession: true };
    }
  }

  return { response: res, newTokens, clearSession: false };
}
