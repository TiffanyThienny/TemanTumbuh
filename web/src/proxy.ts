import { NextResponse, type NextRequest } from "next/server";
import { ACCESS_COOKIE, REFRESH_COOKIE, applyCookies, clearedCookies, tokenCookies } from "@/lib/auth/cookies";
import { decodeJwtClaims, isAccessTokenStale } from "@/lib/auth/jwt";
import { decideAccess } from "@/lib/auth/route-access";
import { refreshTokens } from "@/lib/auth/refresh";
import type { Tokens } from "@/lib/api/types";

/**
 * Route protection for /teacher/* and /admin/* (Next.js 16 "proxy" convention,
 * formerly middleware).
 *
 * SECURITY NOTE: the role is read from an UNVERIFIED decode of the access token.
 * This is a UX convenience only (show the right pages, redirect early). The Go
 * backend verifies the token and enforces role + ownership on every API call,
 * so a forged cookie can at most render an empty shell whose data calls fail.
 */
export async function proxy(req: NextRequest) {
  const { pathname } = req.nextUrl;
  let access = req.cookies.get(ACCESS_COOKIE)?.value;
  const refresh = req.cookies.get(REFRESH_COOKIE)?.value;
  let rotated: Tokens | null = null;
  let clear = false;

  // Proactively refresh on navigation so server components get a valid token
  // (server components cannot write cookies themselves).
  if (refresh && isAccessTokenStale(access)) {
    const base = process.env.API_BASE_URL?.replace(/\/+$/, "");
    if (base) {
      rotated = await refreshTokens(base, refresh);
      if (rotated) access = rotated.access_token;
      else {
        access = undefined;
        clear = true;
      }
    }
  }

  const role = access ? (decodeJwtClaims(access)?.role ?? null) : null;
  const decision = decideAccess(pathname, role);

  let res: NextResponse;
  if (decision.action === "redirect") {
    res = NextResponse.redirect(new URL(decision.to, req.url));
  } else if (rotated) {
    // Make the rotated tokens visible to this request's server components.
    const headers = new Headers(req.headers);
    const others = req.cookies
      .getAll()
      .filter((c) => c.name !== ACCESS_COOKIE && c.name !== REFRESH_COOKIE)
      .map((c) => `${c.name}=${c.value}`);
    others.push(`${ACCESS_COOKIE}=${rotated.access_token}`, `${REFRESH_COOKIE}=${rotated.refresh_token}`);
    headers.set("cookie", others.join("; "));
    res = NextResponse.next({ request: { headers } });
  } else {
    res = NextResponse.next();
  }

  if (rotated) applyCookies(res.cookies, tokenCookies(rotated));
  else if (clear) applyCookies(res.cookies, clearedCookies());
  res.headers.set("Cache-Control", "no-store");
  return res;
}

export const config = {
  matcher: ["/", "/login", "/register", "/teacher/:path*", "/admin/:path*"],
};
