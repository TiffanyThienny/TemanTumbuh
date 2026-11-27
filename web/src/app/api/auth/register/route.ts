import { NextResponse, type NextRequest } from "next/server";
import { teacherRegisterSchema, toTeacherRegisterBody } from "@/lib/validation/auth";
import { applyCookies, tokenCookies } from "@/lib/auth/cookies";
import { isSameOrigin, jsonError, readBackendJson } from "@/lib/bff/http";
import { apiBaseUrl } from "@/lib/env";
import { bffAuthHeaders } from "@/lib/bff/client-ip";
import type { TeacherProfile, Tokens, User } from "@/lib/api/types";

export const dynamic = "force-dynamic";

/** Teacher application only. Admins are never self-registered; parents register in the Android app. */
export async function POST(req: NextRequest) {
  if (!isSameOrigin(req)) return jsonError(403, "FORBIDDEN", "Permintaan lintas situs ditolak.");

  const parsed = teacherRegisterSchema.safeParse(await req.json().catch(() => null));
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
    res = await fetch(`${base}/api/v1/auth/register/teacher`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json", ...bffAuthHeaders(req.headers) },
      body: JSON.stringify(toTeacherRegisterBody(parsed.data)),
      cache: "no-store",
    });
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server TemanTumbuh tidak dapat dihubungi. Coba lagi nanti.");
  }

  const json = (await readBackendJson(res)) as {
    data?: { user: User; tokens: Tokens; teacher_profile: TeacherProfile };
  } | null;
  if (!res.ok || !json?.data) {
    return NextResponse.json(json ?? { error: { code: "BAD_GATEWAY", message: "Respons server tidak valid." } }, {
      status: res.ok ? 502 : res.status,
      headers: { "Cache-Control": "no-store" },
    });
  }

  const { user, tokens, teacher_profile } = json.data;
  const out = NextResponse.json(
    { data: { user, teacher_profile } },
    { status: 201, headers: { "Cache-Control": "no-store" } },
  );
  applyCookies(out.cookies, tokenCookies(tokens));
  return out;
}
