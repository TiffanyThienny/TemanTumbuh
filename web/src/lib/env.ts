// Server-only configuration. Never import this from client components.
export function apiBaseUrl(): string {
  const raw = process.env.API_BASE_URL;
  if (!raw) {
    throw new Error("API_BASE_URL is not set. Copy web/.env.example to web/.env.local and set it.");
  }
  return raw.replace(/\/+$/, "");
}
