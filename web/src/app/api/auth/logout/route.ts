import { NextResponse, type NextRequest } from "next/server";
import { applyCookies, clearedCookies, REFRESH_COOKIE } from "@/lib/auth/cookies";
import { isSameOrigin, jsonError } from "@/lib/bff/http";
import { apiBaseUrl } from "@/lib/env";

export const dynamic = "force-dynamic";

export async function POST(req: NextRequest) {
  if (!isSameOrigin(req)) return jsonError(403, "FORBIDDEN", "Permintaan lintas situs ditolak.");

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
      // Backend unreachable: still clear local cookies. The refresh token expires server-side.
    }
  }
  const res = new NextResponse(null, { status: 204, headers: { "Cache-Control": "no-store" } });
  applyCookies(res.cookies, clearedCookies());
  return res;
}
