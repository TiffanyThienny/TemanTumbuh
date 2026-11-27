import type { Tokens } from "@/lib/api/types";

export const ACCESS_COOKIE = "tt_access";
export const REFRESH_COOKIE = "tt_refresh";
export const REFRESH_MAX_AGE_SECONDS = 30 * 24 * 60 * 60; // matches backend refresh lifetime (30 days)

export interface CookieSpec {
  name: string;
  value: string;
  options: {
    httpOnly: true;
    secure: boolean;
    sameSite: "lax";
    path: "/";
    maxAge: number;
  };
}

const secure = () => process.env.NODE_ENV === "production";

/** httpOnly cookies: tokens are never readable by browser JavaScript. */
export function tokenCookies(tokens: Tokens): CookieSpec[] {
  return [
    {
      name: ACCESS_COOKIE,
      value: tokens.access_token,
      options: { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: Math.max(1, tokens.expires_in) },
    },
    {
      name: REFRESH_COOKIE,
      value: tokens.refresh_token,
      options: { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: REFRESH_MAX_AGE_SECONDS },
    },
  ];
}

export function clearedCookies(): CookieSpec[] {
  return [ACCESS_COOKIE, REFRESH_COOKIE].map((name) => ({
    name,
    value: "",
    options: { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: 0 },
  }));
}

interface CookieWriter {
  set(name: string, value: string, options: CookieSpec["options"]): unknown;
}

export function applyCookies(target: CookieWriter, specs: CookieSpec[]) {
  for (const c of specs) target.set(c.name, c.value, c.options);
}
