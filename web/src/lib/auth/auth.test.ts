import { describe, expect, it } from "vitest";
import { decideAccess, homeForRole, safeNextPath } from "./route-access";
import { decodeJwtClaims, isAccessTokenStale } from "./jwt";
import type { Role } from "@/lib/api/types";

function b64url(s: string) {
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
function makeToken(payload: object) {
  return `${b64url(JSON.stringify({ alg: "HS256", typ: "JWT" }))}.${b64url(JSON.stringify(payload))}.sig`;
}
/** Same composition as src/proxy.ts: unverified decode → role → decision. */
function decideForToken(path: string, token: string | undefined) {
  const role = token ? (decodeJwtClaims(token)?.role ?? null) : null;
  return decideAccess(path, role);
}

describe("decideAccess", () => {
  it("TEACHER may open /teacher pages but not /admin", () => {
    expect(decideAccess("/teacher/dashboard", "TEACHER")).toEqual({ action: "allow" });
    expect(decideAccess("/teacher", "TEACHER")).toEqual({ action: "allow" });
    expect(decideAccess("/admin/users", "TEACHER")).toEqual({ action: "redirect", to: "/teacher/dashboard" });
  });

  it("ADMIN may open /admin pages but not /teacher", () => {
    expect(decideAccess("/admin/dashboard", "ADMIN")).toEqual({ action: "allow" });
    expect(decideAccess("/teacher/materials", "ADMIN")).toEqual({ action: "redirect", to: "/admin/dashboard" });
  });

  it("PARENT is denied for both dashboards", () => {
    expect(decideAccess("/teacher/dashboard", "PARENT")).toEqual({ action: "redirect", to: "/login?reason=parent" });
    expect(decideAccess("/admin/dashboard", "PARENT")).toEqual({ action: "redirect", to: "/login?reason=parent" });
  });

  it("no role redirects protected pages to login with next", () => {
    expect(decideAccess("/admin/users", null)).toEqual({ action: "redirect", to: "/login?next=%2Fadmin%2Fusers" });
    expect(decideAccess("/teacher/dashboard", undefined)).toEqual({ action: "redirect", to: "/login?next=%2Fteacher%2Fdashboard" });
  });

  it("does not treat lookalike prefixes as protected", () => {
    expect(decideAccess("/teachers-info", null)).toEqual({ action: "allow" });
  });

  it("handles /, /login and /register", () => {
    expect(decideAccess("/", null)).toEqual({ action: "allow" });
    expect(decideAccess("/", "PARENT")).toEqual({ action: "allow" });
    expect(decideAccess("/", "ADMIN")).toEqual({ action: "redirect", to: "/admin/dashboard" });
    expect(decideAccess("/", "TEACHER")).toEqual({ action: "redirect", to: "/teacher/dashboard" });
    expect(decideAccess("/login", null)).toEqual({ action: "allow" });
    expect(decideAccess("/login", "PARENT")).toEqual({ action: "allow" });
    expect(decideAccess("/register", "TEACHER")).toEqual({ action: "redirect", to: "/teacher/dashboard" });
  });

  it("homeForRole", () => {
    expect(homeForRole("TEACHER")).toBe("/teacher/dashboard");
    expect(homeForRole("ADMIN")).toBe("/admin/dashboard");
    expect(homeForRole("PARENT")).toBe("/login");
    expect(homeForRole(null)).toBe("/login");
  });

  it("safeNextPath only accepts same-site paths the role may open", () => {
    expect(safeNextPath("/teacher/materials", "TEACHER")).toBe("/teacher/materials");
    expect(safeNextPath("/admin/users", "TEACHER")).toBe("/teacher/dashboard");
    expect(safeNextPath("//evil.example", "ADMIN")).toBe("/admin/dashboard");
    expect(safeNextPath("https://evil.example", "ADMIN")).toBe("/admin/dashboard");
    expect(safeNextPath(null, "ADMIN")).toBe("/admin/dashboard");
    // Review F-04: backslash / control-character variants that browsers resolve to another origin.
    expect(safeNextPath("/\\evil.example", "ADMIN")).toBe("/admin/dashboard");
    expect(safeNextPath("/\t/evil.example", "ADMIN")).toBe("/admin/dashboard");
    expect(safeNextPath("/\\\\evil.example/admin", "ADMIN")).toBe("/admin/dashboard");
    expect(safeNextPath("/admin/users?q=a#top", "ADMIN")).toBe("/admin/users?q=a#top");
  });
});

describe("token → access decision", () => {
  it("valid tokens route by role", () => {
    expect(decideForToken("/teacher/dashboard", makeToken({ sub: "u1", role: "TEACHER" }))).toEqual({ action: "allow" });
    expect(decideForToken("/admin/dashboard", makeToken({ sub: "u1", role: "ADMIN" }))).toEqual({ action: "allow" });
    expect(decideForToken("/admin/dashboard", makeToken({ role: "PARENT" as Role }))).toEqual({
      action: "redirect",
      to: "/login?reason=parent",
    });
  });

  it("missing or invalid tokens go to login", () => {
    const login = { action: "redirect", to: "/login?next=%2Fteacher%2Fdashboard" };
    expect(decideForToken("/teacher/dashboard", undefined)).toEqual(login);
    expect(decideForToken("/teacher/dashboard", "garbage")).toEqual(login);
    expect(decideForToken("/teacher/dashboard", "a.%%%.c")).toEqual(login);
    expect(decideForToken("/teacher/dashboard", makeToken({ sub: "u1" }))).toEqual(login);
  });
});

describe("decodeJwtClaims", () => {
  it("decodes a well-formed payload (base64url, unicode)", () => {
    expect(decodeJwtClaims(makeToken({ sub: "u1", role: "ADMIN", exp: 100 }))).toEqual({ sub: "u1", role: "ADMIN", exp: 100 });
    const utf8 = btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify({ sub: "ñ" }))))
      .replace(/\+/g, "-")
      .replace(/\//g, "_")
      .replace(/=+$/, "");
    expect(decodeJwtClaims(`h.${utf8}.s`)).toEqual({ sub: "ñ" });
  });

  it("returns null for malformed tokens", () => {
    expect(decodeJwtClaims(undefined)).toBeNull();
    expect(decodeJwtClaims(null)).toBeNull();
    expect(decodeJwtClaims("")).toBeNull();
    expect(decodeJwtClaims("only.two")).toBeNull();
    expect(decodeJwtClaims("a.b.c.d")).toBeNull();
    expect(decodeJwtClaims("a.!!!.c")).toBeNull();
    expect(decodeJwtClaims(`a.${b64url("not json")}.c`)).toBeNull();
    expect(decodeJwtClaims(`a.${b64url("null")}.c`)).toBeNull();
    expect(decodeJwtClaims(`a.${b64url("42")}.c`)).toBeNull();
  });

  it("isAccessTokenStale treats missing/undecodable/expiring tokens as stale", () => {
    const now = 1_000_000_000_000;
    expect(isAccessTokenStale(undefined, now)).toBe(true);
    expect(isAccessTokenStale("garbage", now)).toBe(true);
    expect(isAccessTokenStale(makeToken({ sub: "u" }), now)).toBe(true);
    expect(isAccessTokenStale(makeToken({ exp: now / 1000 + 10 }), now)).toBe(true);
    expect(isAccessTokenStale(makeToken({ exp: now / 1000 + 600 }), now)).toBe(false);
  });
});
