// Server-only configuration. Never import this from client components.
export function apiBaseUrl(): string {
  const raw = process.env.API_BASE_URL;
  if (!raw) {
    throw new Error("API_BASE_URL is not set. Copy web/.env.example to web/.env.local and set it.");
  }
  return raw.replace(/\/+$/, "");
}

/**
 * Optional public download link of the Android app (e.g. the Google Play page). Only https URLs are used;
 * anything else counts as not set, and the landing page then says the link is not available yet.
 */
export function androidAppUrl(): string | null {
  const raw = process.env.ANDROID_APP_URL?.trim();
  if (!raw) return null;
  try {
    const u = new URL(raw);
    return u.protocol === "https:" ? u.toString() : null;
  } catch {
    return null;
  }
}
