import { describe, expect, it, vi } from "vitest";
import { forwardWithRefresh, isBlockedPath, type ForwardInput } from "./proxy-core";
import type { Tokens } from "@/lib/api/types";

const BASE = "http://backend.test";
const NEW_TOKENS: Tokens = { access_token: "new-access", refresh_token: "new-refresh", token_type: "Bearer", expires_in: 900 };

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}
const expired = () => json(401, { error: { code: "TOKEN_EXPIRED", message: "expired" } });

function input(over: Partial<ForwardInput> = {}): ForwardInput {
  return {
    path: "teacher/materials",
    search: "?page=1",
    method: "GET",
    headers: new Headers({ accept: "application/json", cookie: "tt_access=secret" }),
    body: null,
    accessToken: "old-access",
    refreshToken: "old-refresh",
    ...over,
  };
}
const authOf = (call: unknown[]) => new Headers((call[1] as RequestInit).headers).get("Authorization");

describe("forwardWithRefresh", () => {
  it("passes non-401 responses through and forwards only allowed headers", async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { data: [] }));
    const refresh = vi.fn();
    const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
    expect(r.response.status).toBe(200);
    expect(r.newTokens).toBeNull();
    expect(r.clearSession).toBe(false);
    expect(refresh).not.toHaveBeenCalled();
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(fetch.mock.calls[0][0]).toBe(`${BASE}/api/v1/teacher/materials?page=1`);
    const sent = new Headers((fetch.mock.calls[0][1] as RequestInit).headers);
    expect(sent.get("Authorization")).toBe("Bearer old-access");
    expect(sent.get("cookie")).toBeNull();
    expect((fetch.mock.calls[0][1] as RequestInit).cache).toBe("no-store");
  });

  it("passes 403/500 through without refreshing", async () => {
    for (const status of [403, 500]) {
      const fetch = vi.fn().mockResolvedValue(json(status, { error: { code: "X" } }));
      const refresh = vi.fn();
      const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
      expect(r.response.status).toBe(status);
      expect(r.clearSession).toBe(false);
      expect(refresh).not.toHaveBeenCalled();
    }
  });

  it("401 TOKEN_EXPIRED refreshes once and retries with the new token", async () => {
    const fetch = vi.fn().mockResolvedValueOnce(expired()).mockResolvedValueOnce(json(200, { data: { ok: true } }));
    const refresh = vi.fn().mockResolvedValue(NEW_TOKENS);
    const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(refresh).toHaveBeenCalledWith("old-refresh");
    expect(fetch).toHaveBeenCalledTimes(2);
    expect(authOf(fetch.mock.calls[0])).toBe("Bearer old-access");
    expect(authOf(fetch.mock.calls[1])).toBe("Bearer new-access");
    expect(r.response.status).toBe(200);
    expect(r.newTokens).toEqual(NEW_TOKENS);
    expect(r.clearSession).toBe(false);
  });

  it("re-sends the body on retry for POST", async () => {
    const body = new TextEncoder().encode('{"a":1}').buffer as ArrayBuffer;
    const fetch = vi.fn().mockResolvedValueOnce(expired()).mockResolvedValueOnce(json(201, {}));
    const refresh = vi.fn().mockResolvedValue(NEW_TOKENS);
    await forwardWithRefresh(input({ method: "POST", body }), { baseUrl: BASE, fetch, refresh });
    expect((fetch.mock.calls[1][1] as RequestInit).body).toBe(body);
  });

  it("refresh failure clears the session without looping", async () => {
    const fetch = vi.fn().mockResolvedValue(expired());
    const refresh = vi.fn().mockResolvedValue(null);
    const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(r.response.status).toBe(401);
    expect(r.clearSession).toBe(true);
    expect(r.newTokens).toBeNull();
    expect(await r.response.json()).toEqual({ error: { code: "UNAUTHENTICATED", message: expect.any(String) } });
  });

  it("a second 401 after refresh clears the session (no second refresh)", async () => {
    const fetch = vi.fn().mockResolvedValue(expired());
    const refresh = vi.fn().mockResolvedValue(NEW_TOKENS);
    const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(fetch).toHaveBeenCalledTimes(2);
    expect(r.response.status).toBe(401);
    expect(r.clearSession).toBe(true);
    expect(r.newTokens).toBeNull();
  });

  it("401 TOKEN_EXPIRED without refresh token clears the session", async () => {
    const fetch = vi.fn().mockResolvedValue(expired());
    const refresh = vi.fn();
    const r = await forwardWithRefresh(input({ refreshToken: undefined }), { baseUrl: BASE, fetch, refresh });
    expect(refresh).not.toHaveBeenCalled();
    expect(r.clearSession).toBe(true);
    expect(r.response.status).toBe(401);
  });

  it("401 with another code (revoked token) clears the session without refresh", async () => {
    const fetch = vi.fn().mockResolvedValue(json(401, { error: { code: "UNAUTHENTICATED" } }));
    const refresh = vi.fn();
    const r = await forwardWithRefresh(input(), { baseUrl: BASE, fetch, refresh });
    expect(refresh).not.toHaveBeenCalled();
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(r.response.status).toBe(401);
    expect(r.clearSession).toBe(true);
  });

  it("missing access cookie with refresh token refreshes before the first call", async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, {}));
    const refresh = vi.fn().mockResolvedValue(NEW_TOKENS);
    const r = await forwardWithRefresh(input({ accessToken: undefined }), { baseUrl: BASE, fetch, refresh });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(authOf(fetch.mock.calls[0])).toBe("Bearer new-access");
    expect(r.newTokens).toEqual(NEW_TOKENS);
  });

  it("missing access cookie and failed refresh never calls the backend", async () => {
    const fetch = vi.fn();
    const refresh = vi.fn().mockResolvedValue(null);
    const r = await forwardWithRefresh(input({ accessToken: undefined }), { baseUrl: BASE, fetch, refresh });
    expect(fetch).not.toHaveBeenCalled();
    expect(r.clearSession).toBe(true);
    expect(r.response.status).toBe(401);
  });
});

describe("isBlockedPath", () => {
  it("blocks auth, payments and traversal paths", () => {
    for (const p of ["auth", "auth/refresh", "/auth/login", "AUTH/refresh", "payments/webhook", "teacher/../auth/refresh", "./admin", "a/./b"]) {
      expect(isBlockedPath(p), p).toBe(true);
    }
  });

  it("allows normal API paths", () => {
    for (const p of ["teacher/materials", "admin/users", "notifications/read-all", "authors", "files/public/x.png"]) {
      expect(isBlockedPath(p), p).toBe(false);
    }
  });
});
