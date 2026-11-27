import type { Role } from "@/lib/api/types";

export interface AccessClaims {
  sub?: string;
  role?: Role;
  ver?: number;
  exp?: number;
}

function base64UrlDecode(input: string): string {
  const b64 = input.replace(/-/g, "+").replace(/_/g, "/");
  const padded = b64 + "=".repeat((4 - (b64.length % 4)) % 4);
  // atob is available in Node 16+, edge and browsers.
  const binary = atob(padded);
  const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
  return new TextDecoder().decode(bytes);
}

/**
 * Decodes the JWT payload WITHOUT verifying the signature.
 * Use only for UX decisions (routing, showing the right shell). The backend
 * verifies the token on every request and is the only authority.
 */
export function decodeJwtClaims(token: string | undefined | null): AccessClaims | null {
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const payload = JSON.parse(base64UrlDecode(parts[1])) as unknown;
    if (!payload || typeof payload !== "object") return null;
    return payload as AccessClaims;
  } catch {
    return null;
  }
}

/** True when the token is missing, undecodable, or expires within `skewSeconds`. */
export function isAccessTokenStale(token: string | undefined | null, nowMs = Date.now(), skewSeconds = 30): boolean {
  const claims = decodeJwtClaims(token);
  if (!claims || typeof claims.exp !== "number") return true;
  return claims.exp * 1000 <= nowMs + skewSeconds * 1000;
}
