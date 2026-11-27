import { NextResponse, type NextRequest } from "next/server";
import { loginSchema } from "@/lib/validation/auth";
import { applyCookies, tokenCookies } from "@/lib/auth/cookies";
import { isSameOrigin, jsonError, readBackendJson } from "@/lib/bff/http";
import { apiBaseUrl } from "@/lib/env";
import { bffAuthHeaders } from "@/lib/bff/client-ip";
import type { Tokens, User } from "@/lib/api/types";

export const dynamic = "force-dynamic";

export async function POST(req: NextRequest) {
  if (!isSameOrigin(req)) return jsonError(403, "FORBIDDEN", "Permintaan lintas situs ditolak.");

  const parsed = loginSchema.safeParse(await req.json().catch(() => null));
  if (!parsed.success) {
    const details: Record<string, string> = {};
    for (const issue of parsed.error.issues) details[String(issue.path[0] ?? "form")] = issue.message;
    return jsonError(422, "VALIDATION_ERROR", "Periksa kembali isian kamu.", details);
  }

  let base: string;
  try {
    base = apiBaseUrl();
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server belum dikonfigurasi (API_BASE_URL).");
  }

  let res: Response;
  try {
    res = await fetch(`${base}/api/v1/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json", ...bffAuthHeaders(req.headers) },
      body: JSON.stringify(parsed.data),
      cache: "no-store",
    });
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server TemanTumbuh tidak dapat dihubungi. Coba lagi nanti.");
  }

  const json = (await readBackendJson(res)) as { data?: { user: User; tokens: Tokens } } | null;
  if (!res.ok || !json?.data) {
    return NextResponse.json(json ?? { error: { code: "BAD_GATEWAY", message: "Respons server tidak valid." } }, {
      status: res.ok ? 502 : res.status,
      headers: { "Cache-Control": "no-store" },
    });
  }

  const { user, tokens } = json.data;
  if (user.role === "PARENT") {
    // Parents use the Android app. Revoke the just-issued refresh token; never set cookies.
    await fetch(`${base}/api/v1/auth/logout`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refresh_token: tokens.refresh_token }),
      cache: "no-store",
    }).catch(() => undefined);
    return jsonError(403, "PARENT_ACCOUNT", "Akun orang tua menggunakan aplikasi Android.");
  }

  // Tokens stay server-side; the browser only receives the user.
  const out = NextResponse.json({ data: { user } }, { headers: { "Cache-Control": "no-store" } });
  applyCookies(out.cookies, tokenCookies(tokens));
  return out;
}
