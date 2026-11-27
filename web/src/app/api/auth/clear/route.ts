import { NextResponse, type NextRequest } from "next/server";
import { applyCookies, clearedCookies, REFRESH_COOKIE } from "@/lib/auth/cookies";
import { apiBaseUrl } from "@/lib/env";

export const dynamic = "force-dynamic";

const REASONS = new Set(["expired", "parent", "suspended", "forbidden"]);

/**
 * Clears the session cookies and sends the user to /login. Used by server
 * layouts when the backend rejects the stored token, which avoids a redirect
 * loop between /login (cookie looks valid) and the protected area.
 */
export async function GET(req: NextRequest) {
  const reason = req.nextUrl.searchParams.get("reason");
  const refresh = req.cookies.get(REFRESH_COOKIE)?.value;
  if (refresh) {
    try {
      await fetch(`${apiBaseUrl()}/api/v1/auth/logout`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refresh_token: refresh }),
        cache: "no-store",
      });
    } catch {
      // ignore
    }
  }
  const to = new URL("/login", req.url);
  if (reason && REASONS.has(reason)) to.searchParams.set("reason", reason);
  const res = NextResponse.redirect(to);
  res.headers.set("Cache-Control", "no-store");
  applyCookies(res.cookies, clearedCookies());
  return res;
}
