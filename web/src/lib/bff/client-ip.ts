// Server-only. Lets the backend rate-limit auth requests per real client instead of per BFF host.
//
// The backend trusts X-TT-Client-IP only when X-TT-BFF-Key matches its BFF_SHARED_SECRET, so a
// browser cannot spoof it by calling the backend directly. The client IP is read from the first
// X-Forwarded-For hop, which must be set (overwritten) by the reverse proxy in front of Next.js.

type HeaderSource = { get(name: string): string | null };

export function clientIp(headers: HeaderSource): string | null {
  const xff = headers.get("x-forwarded-for");
  const first = xff?.split(",")[0]?.trim();
  const ip = first || headers.get("x-real-ip")?.trim() || "";
  // Accept only plausible IPv4/IPv6 literals.
  return /^[0-9a-fA-F:.]{2,45}$/.test(ip) ? ip : null;
}

export function bffAuthHeaders(headers: HeaderSource): Record<string, string> {
  const secret = process.env.BFF_SHARED_SECRET;
  if (!secret) return {};
  const ip = clientIp(headers);
  return ip ? { "X-TT-BFF-Key": secret, "X-TT-Client-IP": ip } : {};
}
