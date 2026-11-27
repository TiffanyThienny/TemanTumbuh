import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { apiGet, apiList, apiSend, buildQuery, proxyUrl, resolveFileUrl } from "./client";
import { ApiError } from "./errors";

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

const assign = vi.fn();
const originalLocation = window.location;

function setPath(pathname: string) {
  Object.defineProperty(window, "location", {
    configurable: true,
    value: { ...originalLocation, pathname, assign },
  });
}

beforeEach(() => {
  assign.mockReset();
  setPath("/teacher/dashboard");
});
afterEach(() => {
  Object.defineProperty(window, "location", { configurable: true, value: originalLocation });
  vi.unstubAllGlobals();
});

describe("query helpers", () => {
  it("buildQuery drops empty values", () => {
    expect(buildQuery({ a: 1, b: "", c: null, d: undefined, e: false, q: "x y" })).toBe("?a=1&e=false&q=x+y");
    expect(buildQuery()).toBe("");
    expect(proxyUrl("/teacher/materials", { page: 2 })).toBe("/api/proxy/teacher/materials?page=2");
  });
});

describe("apiList", () => {
  it("keeps server meta when present", async () => {
    const fetch = vi.fn().mockResolvedValue(json(200, { data: [{ id: 1 }], meta: { page: 2, page_size: 10, total: 11 } }));
    vi.stubGlobal("fetch", fetch);
    const r = await apiList<{ id: number }>("teacher/materials", { page: 2 });
    expect(r).toEqual({ data: [{ id: 1 }], meta: { page: 2, page_size: 10, total: 11 } });
    expect(fetch.mock.calls[0][0]).toBe("/api/proxy/teacher/materials?page=2");
    expect((fetch.mock.calls[0][1] as RequestInit).cache).toBe("no-store");
  });

  it("handles arrays without meta", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(200, { data: [{ id: 1 }, { id: 2 }] })));
    expect(await apiList("categories")).toEqual({ data: [{ id: 1 }, { id: 2 }], meta: { page: 1, page_size: 2, total: 2 } });
  });

  it("handles data: null", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(200, { data: null })));
    expect(await apiList("categories")).toEqual({ data: [], meta: { page: 1, page_size: 0, total: 0 } });
  });
});

describe("errors and 401", () => {
  it("401 throws ApiError and redirects through /api/auth/clear", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(401, { error: { code: "UNAUTHENTICATED", message: "Sesi berakhir." } })));
    const err = await apiGet("teacher/dashboard").catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).status).toBe(401);
    expect((err as ApiError).code).toBe("UNAUTHENTICATED");
    expect(assign).toHaveBeenCalledWith("/api/auth/clear?reason=expired");
  });

  it("401 on the login page does not redirect (no loop)", async () => {
    setPath("/login");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(401, { error: { code: "UNAUTHENTICATED" } })));
    await expect(apiGet("me")).rejects.toBeInstanceOf(ApiError);
    expect(assign).not.toHaveBeenCalled();
  });

  it("403 throws without redirecting and keeps code/details", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(403, { error: { code: "FORBIDDEN", message: "" } })));
    const err = (await apiGet("admin/users").catch((e: unknown) => e)) as ApiError;
    expect(err.status).toBe(403);
    expect(err.code).toBe("FORBIDDEN");
    expect(err.message).toBe("Kamu tidak memiliki akses untuk tindakan ini.");
    expect(assign).not.toHaveBeenCalled();
  });

  it("network failure becomes NETWORK_ERROR", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    const err = (await apiGet("x").catch((e: unknown) => e)) as ApiError;
    expect(err.code).toBe("NETWORK_ERROR");
    expect(err.status).toBe(0);
  });

  it("apiSend sends JSON and tolerates 204", async () => {
    const fetch = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetch);
    expect(await apiSend("POST", "notifications/read-all", { a: 1 })).toBeUndefined();
    const init = fetch.mock.calls[0][1] as RequestInit;
    expect(init.method).toBe("POST");
    expect(init.body).toBe('{"a":1}');
    expect((init.headers as Record<string, string>)["Content-Type"]).toBe("application/json");
  });
});

describe("resolveFileUrl", () => {
  it("keeps absolute URLs and proxies API-relative paths", () => {
    expect(resolveFileUrl("https://cdn.example.com/a.png")).toBe("https://cdn.example.com/a.png");
    expect(resolveFileUrl("http://localhost:8080/x.pdf")).toBe("http://localhost:8080/x.pdf");
    expect(resolveFileUrl("/api/v1/files/public/a.png")).toBe("/api/proxy/files/public/a.png");
    expect(resolveFileUrl("/files/public/a.png")).toBe("/api/proxy/files/public/a.png");
    expect(resolveFileUrl("files/public/a.png")).toBe("/api/proxy/files/public/a.png");
    expect(resolveFileUrl(null)).toBeNull();
    expect(resolveFileUrl("")).toBeNull();
  });
});
