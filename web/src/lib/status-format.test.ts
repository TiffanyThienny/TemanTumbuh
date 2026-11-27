import { describe, expect, it } from "vitest";
import { statusMeta, statusOptions } from "./status";
import {
  formatBps,
  formatBytes,
  formatDate,
  formatDateTime,
  formatIDR,
  formatNumber,
  formatTime,
  jakartaDateString,
  jakartaLocalToUtcIso,
} from "./format";

const DASH = "\u2013";
/** Intl inserts NBSP / narrow NBSP; normalise for readable assertions. */
const n = (s: string) => s.replace(/[\u00a0\u202f]/g, " ");

describe("statusMeta", () => {
  it("maps material statuses", () => {
    expect(statusMeta("material", "DRAFT")).toEqual({ label: "Draf", tone: "neutral", icon: "edit" });
    expect(statusMeta("material", "PENDING").label).toBe("Menunggu Review");
    expect(statusMeta("material", "APPROVED")).toMatchObject({ label: "Disetujui", tone: "success" });
    expect(statusMeta("material", "REJECTED")).toMatchObject({ label: "Ditolak", tone: "error" });
    expect(statusMeta("material", "UNPUBLISHED").label).toBe("Tidak Tayang");
  });

  it("maps payment statuses", () => {
    expect(statusMeta("payment", "PENDING")).toMatchObject({ label: "Menunggu Pembayaran", tone: "warning" });
    expect(statusMeta("payment", "PAID")).toMatchObject({ label: "Lunas", tone: "success" });
    expect(statusMeta("payment", "FAILED").label).toBe("Gagal");
    expect(statusMeta("payment", "EXPIRED").label).toBe("Kedaluwarsa");
    expect(statusMeta("payment", "CANCELLED").label).toBe("Dibatalkan");
    expect(statusMeta("payment", "REFUNDED")).toMatchObject({ label: "Dikembalikan", tone: "info" });
  });

  it("maps booking statuses", () => {
    expect(statusMeta("booking", "PENDING_PAYMENT").label).toBe("Menunggu Pembayaran");
    expect(statusMeta("booking", "WAITING_CONFIRMATION").label).toBe("Menunggu Konfirmasi");
    expect(statusMeta("booking", "CONFIRMED")).toMatchObject({ label: "Terkonfirmasi", tone: "success" });
    expect(statusMeta("booking", "COMPLETED").label).toBe("Selesai");
    expect(statusMeta("booking", "NO_SHOW").label).toBe("Tidak Hadir");
  });

  it("falls back safely for unknown and empty values", () => {
    expect(statusMeta("material", "SOMETHING_NEW")).toEqual({ label: "SOMETHING_NEW", tone: "neutral", icon: "block" });
    expect(statusMeta("payment", null)).toEqual({ label: DASH, tone: "neutral", icon: "block" });
    expect(statusMeta("booking", undefined).label).toBe(DASH);
    expect(statusMeta("booking", "").label).toBe(DASH);
    // Value from another domain is not leaked.
    expect(statusMeta("material", "PAID").label).toBe("PAID");
  });

  it("statusOptions lists every mapped value", () => {
    expect(statusOptions("material").map((o) => o.value)).toEqual(["DRAFT", "PENDING", "APPROVED", "REJECTED", "UNPUBLISHED"]);
  });
});

describe("format", () => {
  it("formats IDR with Rp and dot thousands separators, no decimals", () => {
    expect(n(formatIDR(150000))).toBe("Rp 150.000");
    expect(n(formatIDR(1234567))).toBe("Rp 1.234.567");
    expect(n(formatIDR(0))).toBe("Rp 0");
    expect(formatIDR(null)).toBe(DASH);
    expect(formatIDR(undefined)).toBe(DASH);
    expect(formatIDR(Number.NaN)).toBe(DASH);
  });

  it("formats numbers, bytes and basis points in id-ID", () => {
    expect(formatNumber(1234567)).toBe("1.234.567");
    expect(formatNumber(null)).toBe(DASH);
    expect(formatBytes(512)).toBe("512 B");
    expect(formatBytes(1536)).toBe("1,5 KB");
    expect(formatBytes(5 * 1024 * 1024)).toBe("5,0 MB");
    expect(formatBps(1500)).toBe("15%");
    expect(formatBps(1250)).toBe("12,5%");
  });

  it("formats dates in Asia/Jakarta (UTC+7)", () => {
    // 2024-12-31T18:30Z is 2025-01-01 01:30 in Jakarta.
    const iso = "2024-12-31T18:30:00Z";
    expect(n(formatDate(iso))).toBe("1 Jan 2025");
    expect(n(formatDateTime(iso))).toMatch(/^1 Jan 2025.*01[.:]30 WIB$/);
    expect(formatTime(iso)).toMatch(/^01[.:]30$/);
    expect(jakartaDateString(new Date(iso))).toBe("2025-01-01");
    expect(formatDate("not a date")).toBe(DASH);
    expect(formatDateTime(null)).toBe(DASH);
  });

  it("converts Jakarta datetime-local to UTC ISO", () => {
    expect(jakartaLocalToUtcIso("2025-01-01T01:30")).toBe("2024-12-31T18:30:00.000Z");
    expect(jakartaLocalToUtcIso("2025-01-01")).toBeNull();
  });
});
