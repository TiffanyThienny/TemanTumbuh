import type { Role } from "@/lib/api/types";

export type AccessDecision =
  | { action: "allow" }
  | { action: "redirect"; to: string };

export const PROTECTED_PREFIXES: Record<string, Role> = {
  "/teacher": "TEACHER",
  "/admin": "ADMIN",
};

export function homeForRole(role: Role | null | undefined): string {
  if (role === "TEACHER") return "/teacher/dashboard";
  if (role === "ADMIN") return "/admin/dashboard";
  return "/login";
}

function requiredRoleFor(pathname: string): Role | null {
  for (const [prefix, role] of Object.entries(PROTECTED_PREFIXES)) {
    if (pathname === prefix || pathname.startsWith(prefix + "/")) return role;
  }
  return null;
}

/**
 * Pure routing decision used by src/proxy.ts.
 * UX only: the role comes from an unverified JWT decode. The backend enforces
 * authentication and authorization on every API call.
 */
export function decideAccess(pathname: string, role: Role | null | undefined): AccessDecision {
  const required = requiredRoleFor(pathname);

  if (pathname === "/login" || pathname === "/register") {
    if (role === "TEACHER" || role === "ADMIN") return { action: "redirect", to: homeForRole(role) };
    return { action: "allow" };
  }

  // TT-040: "/" is the public landing page; signed-in Teachers and Admins go straight to their dashboard.
  if (pathname === "/") {
    if (role === "TEACHER" || role === "ADMIN") return { action: "redirect", to: homeForRole(role) };
    return { action: "allow" };
  }

  if (!required) return { action: "allow" };

  if (!role) {
    return { action: "redirect", to: `/login?next=${encodeURIComponent(pathname)}` };
  }
  if (role === "PARENT") {
    return { action: "redirect", to: "/login?reason=parent" };
  }
  if (role !== required) {
    return { action: "redirect", to: homeForRole(role) };
  }
  return { action: "allow" };
}

const SAFE_BASE = "https://temantumbuh.invalid";

/**
 * Only allow same-origin relative paths as post-login redirect targets. The candidate is resolved
 * with the WHATWG URL parser (as browsers do), so tricks like "/\evil.example" or "/\t/evil" that
 * browsers treat as protocol-relative URLs are rejected.
 */
export function safeNextPath(next: string | null | undefined, role: Role): string {
  if (!next || !next.startsWith("/") || /[\\\u0000-\u001f\u007f\s]/.test(next)) return homeForRole(role);
  let u: URL;
  try {
    u = new URL(next, SAFE_BASE);
  } catch {
    return homeForRole(role);
  }
  if (u.origin !== SAFE_BASE) return homeForRole(role);
  const path = u.pathname + u.search + u.hash;
  if (path.startsWith("//") || decideAccess(u.pathname, role).action !== "allow") return homeForRole(role);
  return path;
}
