export const TIME_ZONE = "Asia/Jakarta";

const idr = new Intl.NumberFormat("id-ID", { style: "currency", currency: "IDR", maximumFractionDigits: 0 });
const num = new Intl.NumberFormat("id-ID");

/** Money is integer IDR from the server. */
export function formatIDR(amount: number | null | undefined): string {
  if (amount === null || amount === undefined || Number.isNaN(amount)) return "–";
  return idr.format(amount);
}

export function formatNumber(n: number | null | undefined): string {
  if (n === null || n === undefined || Number.isNaN(n)) return "–";
  return num.format(n);
}

function toDate(v: string | Date | null | undefined): Date | null {
  if (!v) return null;
  const d = v instanceof Date ? v : new Date(v);
  return Number.isNaN(d.getTime()) ? null : d;
}

export function formatDate(v: string | Date | null | undefined): string {
  const d = toDate(v);
  if (!d) return "–";
  return new Intl.DateTimeFormat("id-ID", { timeZone: TIME_ZONE, day: "numeric", month: "short", year: "numeric" }).format(d);
}

export function formatDateTime(v: string | Date | null | undefined): string {
  const d = toDate(v);
  if (!d) return "–";
  const s = new Intl.DateTimeFormat("id-ID", {
    timeZone: TIME_ZONE,
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).format(d);
  return `${s} WIB`;
}

export function formatTime(v: string | Date | null | undefined): string {
  const d = toDate(v);
  if (!d) return "–";
  return new Intl.DateTimeFormat("id-ID", { timeZone: TIME_ZONE, hour: "2-digit", minute: "2-digit", hour12: false }).format(d);
}

/** "5 menit lalu" style relative time. */
export function formatRelative(v: string | Date | null | undefined, now: Date = new Date()): string {
  const d = toDate(v);
  if (!d) return "–";
  const diffSec = Math.round((d.getTime() - now.getTime()) / 1000);
  const rtf = new Intl.RelativeTimeFormat("id-ID", { numeric: "auto" });
  const abs = Math.abs(diffSec);
  if (abs < 60) return rtf.format(diffSec, "second");
  if (abs < 3600) return rtf.format(Math.round(diffSec / 60), "minute");
  if (abs < 86400) return rtf.format(Math.round(diffSec / 3600), "hour");
  if (abs < 86400 * 7) return rtf.format(Math.round(diffSec / 86400), "day");
  return formatDate(d);
}

export function formatBytes(bytes: number | null | undefined): string {
  if (bytes === null || bytes === undefined) return "–";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1).replace(".", ",")} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1).replace(".", ",")} MB`;
}

/** Basis points → "15%" / "12,5%". */
export function formatBps(bps: number | null | undefined): string {
  if (bps === null || bps === undefined) return "–";
  return `${new Intl.NumberFormat("id-ID", { maximumFractionDigits: 2 }).format(bps / 100)}%`;
}

/** YYYY-MM-DD for a date in Asia/Jakarta. */
export function jakartaDateString(d: Date = new Date()): string {
  const parts = new Intl.DateTimeFormat("en-CA", { timeZone: TIME_ZONE, year: "numeric", month: "2-digit", day: "2-digit" }).formatToParts(d);
  const get = (t: string) => parts.find((p) => p.type === t)?.value ?? "";
  return `${get("year")}-${get("month")}-${get("day")}`;
}

/**
 * Booking limit (TT-032, `docs/api/api.md` "Booking limit"): the Asia/Jakarta date of `now` plus
 * one calendar month, clamped to the last day of that month (Jan 31 → Feb 28/29). UX only; the
 * backend decides and answers 422 `BOOKING_TOO_FAR`.
 */
export function bookingMaxDate(now: Date = new Date()): string {
  const [y, m, d] = jakartaDateString(now).split("-").map(Number) as [number, number, number];
  const ty = m === 12 ? y + 1 : y;
  const tm = m === 12 ? 1 : m + 1; // 1-based
  const lastDay = new Date(Date.UTC(ty, tm, 0)).getUTCDate();
  const day = Math.min(d, lastDay);
  return `${ty}-${String(tm).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

/**
 * Converts a `datetime-local` value (interpreted as Asia/Jakarta, UTC+7, no DST)
 * into an RFC 3339 UTC string.
 */
export function jakartaLocalToUtcIso(local: string): string | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/.exec(local);
  if (!m) return null;
  const [, y, mo, d, h, mi] = m.map(Number) as unknown as number[];
  const utc = Date.UTC(y, mo - 1, d, h - 7, mi);
  return new Date(utc).toISOString();
}

export const WEEKDAYS_ID = ["Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu"];
