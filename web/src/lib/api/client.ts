"use client";

import { ApiError, toApiError } from "./errors";
import type { ListMeta, Paginated } from "./types";

/** All browser calls go through the same-origin BFF proxy. Tokens live in httpOnly cookies. */
export const PROXY_BASE = "/api/proxy";

export type Query = Record<string, string | number | boolean | null | undefined>;

export function buildQuery(query?: Query): string {
  if (!query) return "";
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(query)) {
    if (v === undefined || v === null || v === "") continue;
    sp.set(k, String(v));
  }
  const s = sp.toString();
  return s ? `?${s}` : "";
}

export function proxyUrl(path: string, query?: Query): string {
  return `${PROXY_BASE}/${path.replace(/^\/+/, "")}${buildQuery(query)}`;
}

function onUnauthenticated() {
  if (typeof window !== "undefined" && !window.location.pathname.startsWith("/login")) {
    // Clears cookies server-side, then lands on /login (avoids a redirect loop).
    // Full navigation on purpose: a route handler must clear httpOnly cookies.
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.assign("/api/auth/clear?reason=expired");
  }
}

async function request(method: string, path: string, opts: { query?: Query; body?: unknown; signal?: AbortSignal } = {}) {
  const headers: Record<string, string> = { Accept: "application/json" };
  let body: BodyInit | undefined;
  if (opts.body instanceof FormData) body = opts.body;
  else if (opts.body !== undefined) {
    headers["Content-Type"] = "application/json";
    body = JSON.stringify(opts.body);
  }
  let res: Response;
  try {
    res = await fetch(proxyUrl(path, opts.query), {
      method,
      headers,
      body,
      credentials: "same-origin",
      cache: "no-store",
      signal: opts.signal,
    });
  } catch (e) {
    if ((e as Error)?.name === "AbortError") throw e;
    throw new ApiError(0, "NETWORK_ERROR", "Periksa koneksi internet kamu.");
  }
  if (res.status === 401) {
    const err = await toApiError(res);
    onUnauthenticated();
    throw err;
  }
  if (!res.ok) throw await toApiError(res);
  return res;
}

export async function apiGet<T>(path: string, query?: Query, signal?: AbortSignal): Promise<T> {
  const res = await request("GET", path, { query, signal });
  const json = (await res.json()) as { data: T };
  return json.data;
}

export async function apiList<T>(path: string, query?: Query, signal?: AbortSignal): Promise<Paginated<T>> {
  const res = await request("GET", path, { query, signal });
  const json = (await res.json()) as { data: T[] | null; meta?: ListMeta };
  const data = json.data ?? [];
  return {
    data,
    meta: json.meta ?? { page: 1, page_size: data.length, total: data.length },
  };
}

export async function apiSend<T = void>(method: "POST" | "PUT" | "PATCH" | "DELETE", path: string, body?: unknown): Promise<T> {
  const res = await request(method, path, { body });
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  if (!text) return undefined as T;
  const json = JSON.parse(text) as { data: T };
  return json.data;
}

export const api = {
  get: apiGet,
  list: apiList,
  post: <T = void>(path: string, body?: unknown) => apiSend<T>("POST", path, body ?? {}),
  put: <T = void>(path: string, body?: unknown) => apiSend<T>("PUT", path, body ?? {}),
  patch: <T = void>(path: string, body?: unknown) => apiSend<T>("PATCH", path, body ?? {}),
  del: <T = void>(path: string) => apiSend<T>("DELETE", path),
};

/**
 * Multipart upload with progress (fetch has no upload progress events).
 * Goes through the same BFF proxy; refresh-and-retry is handled server-side.
 */
export function uploadWithProgress<T>(
  path: string,
  form: FormData,
  onProgress?: (percent: number) => void,
): { promise: Promise<T>; abort: () => void } {
  const xhr = new XMLHttpRequest();
  const promise = new Promise<T>((resolve, reject) => {
    xhr.open("POST", proxyUrl(path));
    xhr.setRequestHeader("Accept", "application/json");
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && onProgress) onProgress(Math.round((e.loaded / e.total) * 100));
    };
    xhr.onerror = () => reject(new ApiError(0, "NETWORK_ERROR", "Unggahan gagal. Periksa koneksi internet kamu."));
    xhr.onabort = () => reject(new ApiError(0, "ABORTED", "Unggahan dibatalkan."));
    xhr.onload = async () => {
      const res = new Response(xhr.responseText || null, {
        status: xhr.status,
        headers: { "Content-Type": xhr.getResponseHeader("content-type") ?? "application/json" },
      });
      if (xhr.status === 401) onUnauthenticated();
      if (xhr.status < 200 || xhr.status >= 300) {
        reject(await toApiError(res));
        return;
      }
      try {
        resolve(xhr.responseText ? ((JSON.parse(xhr.responseText) as { data: T }).data) : (undefined as T));
      } catch {
        resolve(undefined as T);
      }
    };
    xhr.send(form);
  });
  return { promise, abort: () => xhr.abort() };
}

export async function logout(): Promise<void> {
  try {
    await fetch("/api/auth/logout", { method: "POST", credentials: "same-origin" });
  } finally {
    // Full navigation on purpose: drop all client state after the session ends. A deliberate logout lands on
    // the public landing page; session expiry still goes to /login (see the 401 handler above).
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.assign("/");
  }
}

/**
 * Resolves a file URL returned by the API. Absolute URLs are used as-is; API-relative
 * paths (e.g. "/api/v1/files/public/..." or "/files/public/...") go through the proxy.
 */
export function resolveFileUrl(url: string | null | undefined): string | null {
  if (!url) return null;
  if (/^https?:\/\//i.test(url)) return url;
  const p = url.replace(/^\/?(api\/v1\/)?/, "");
  return `${PROXY_BASE}/${p}`;
}
