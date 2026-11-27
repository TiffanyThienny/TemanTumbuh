import { NextResponse, type NextRequest } from "next/server";
import { applyCookies, clearedCookies, tokenCookies } from "@/lib/auth/cookies";
import type { Tokens } from "@/lib/api/types";

export function jsonError(status: number, code: string, message: string, details?: Record<string, string>) {
  return NextResponse.json(
    { error: { code, message, ...(details ? { details } : {}) } },
    { status, headers: { "Cache-Control": "no-store" } },
  );
}

/**
 * CSRF defence in depth (cookies are already SameSite=Lax): state-changing
 * requests must come from this origin.
 */
export function isSameOrigin(req: NextRequest): boolean {
  const method = req.method.toUpperCase();
  if (method === "GET" || method === "HEAD" || method === "OPTIONS") return true;
  const origin = req.headers.get("origin");
  if (!origin) {
    const site = req.headers.get("sec-fetch-site");
    return site === null || site === "same-origin" || site === "none";
  }
  const host = req.headers.get("x-forwarded-host") ?? req.headers.get("host");
  try {
    return new URL(origin).host === host;
  } catch {
    return false;
  }
}

export function withSessionCookies(res: NextResponse, tokens: Tokens | null, clear: boolean) {
  if (clear) applyCookies(res.cookies, clearedCookies());
  else if (tokens) applyCookies(res.cookies, tokenCookies(tokens));
  return res;
}

export async function readBackendJson(res: Response): Promise<unknown> {
  try {
    return await res.json();
  } catch {
    return null;
  }
}
