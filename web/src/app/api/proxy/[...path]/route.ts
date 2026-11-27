import { NextResponse, type NextRequest } from "next/server";
import { ACCESS_COOKIE, REFRESH_COOKIE } from "@/lib/auth/cookies";
import { refreshTokens } from "@/lib/auth/refresh";
import { FORWARD_RESPONSE_HEADERS, forwardWithRefresh, isBlockedPath } from "@/lib/bff/proxy-core";
import { isSameOrigin, jsonError, withSessionCookies } from "@/lib/bff/http";
import { apiBaseUrl } from "@/lib/env";

export const dynamic = "force-dynamic";

async function handle(req: NextRequest, ctx: RouteContext<"/api/proxy/[...path]">) {
  const { path } = await ctx.params;
  const joined = path.map(encodeURIComponent).join("/");

  if (isBlockedPath(path.join("/"))) {
    return jsonError(404, "NOT_FOUND", "Endpoint tidak tersedia melalui proxy.");
  }
  if (!isSameOrigin(req)) {
    return jsonError(403, "FORBIDDEN", "Permintaan lintas situs ditolak.");
  }

  let baseUrl: string;
  try {
    baseUrl = apiBaseUrl();
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server belum dikonfigurasi (API_BASE_URL).");
  }

  const method = req.method.toUpperCase();
  // Buffer the body so the request can be replayed once after a token refresh.
  const body = method === "GET" || method === "HEAD" ? null : await req.arrayBuffer();

  let result;
  try {
    result = await forwardWithRefresh(
      {
        path: joined,
        search: req.nextUrl.search,
        method,
        headers: req.headers,
        body,
        accessToken: req.cookies.get(ACCESS_COOKIE)?.value,
        refreshToken: req.cookies.get(REFRESH_COOKIE)?.value,
      },
      { baseUrl, fetch, refresh: (rt) => refreshTokens(baseUrl, rt) },
    );
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server TemanTumbuh tidak dapat dihubungi. Coba lagi nanti.");
  }

  const upstream = result.response;
  const headers = new Headers({ "Cache-Control": "no-store" });
  for (const name of FORWARD_RESPONSE_HEADERS) {
    const v = upstream.headers.get(name);
    if (v) headers.set(name, v);
  }
  const res = new NextResponse(upstream.status === 204 ? null : upstream.body, {
    status: upstream.status,
    headers,
  });
  return withSessionCookies(res, result.newTokens, result.clearSession);
}

export const GET = handle;
export const POST = handle;
export const PUT = handle;
export const PATCH = handle;
export const DELETE = handle;
