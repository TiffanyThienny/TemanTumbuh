import { NextResponse, type NextRequest } from "next/server";
import { isSameOrigin, jsonError, readBackendJson } from "@/lib/bff/http";
import { apiBaseUrl } from "@/lib/env";
import { bffAuthHeaders } from "@/lib/bff/client-ip";

export const dynamic = "force-dynamic";

export async function POST(req: NextRequest) {
  if (!isSameOrigin(req)) return jsonError(403, "FORBIDDEN", "Permintaan lintas situs ditolak.");
  const body = await req.json().catch(() => null);
  let base: string;
  try {
    base = apiBaseUrl();
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server belum dikonfigurasi (API_BASE_URL).");
  }
  let res: Response;
  try {
    res = await fetch(`${base}/api/v1/auth/forgot-password`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json", ...bffAuthHeaders(req.headers) },
      body: JSON.stringify(body ?? {}),
      cache: "no-store",
    });
  } catch {
    return jsonError(503, "SERVICE_UNAVAILABLE", "Server TemanTumbuh tidak dapat dihubungi. Coba lagi nanti.");
  }
  const json = await readBackendJson(res);
  return NextResponse.json(json ?? { error: { code: "BAD_GATEWAY", message: "Respons server tidak valid." } }, {
    status: res.ok ? 200 : res.status,
    headers: { "Cache-Control": "no-store" },
  });
}
