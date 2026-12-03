import { describe, expect, it } from "vitest";
import { byteLength, emailLocalPart, passwordChecks, passwordError, PASSWORD_EMAIL_ERROR } from "./password";
import { isValidIndonesianMobile, normalizeIndonesianMobile } from "./phone";
import { bookingMaxDate } from "@/lib/format";

describe("password policy (TT-034)", () => {
  it("counts UTF-8 bytes like the backend", () => {
    expect(byteLength("abc")).toBe(3);
    expect(byteLength("é")).toBe(2);
    // 9 characters but 10 bytes: long enough.
    expect(passwordError("Abcdef#1é")).toBeNull();
    // 70 ASCII + one 4-byte emoji = 74 bytes: too long.
    expect(passwordError("Aa#1" + "x".repeat(66) + "😀")).toMatch(/terlalu panjang/);
  });

  it("lists every rule with its state, the email rule only when the local part has >= 3 characters", () => {
    const ids = (pw: string, email?: string) => passwordChecks(pw, email).map((c) => [c.id, c.ok]);
    expect(ids("")).toEqual([
      ["length", false],
      ["lower", false],
      ["upper", false],
      ["digit", false],
      ["symbol", false],
    ]);
    expect(ids("Abcdefg#12", "sari@example.com")).toEqual([
      ["length", true],
      ["lower", true],
      ["upper", true],
      ["digit", true],
      ["symbol", true],
      ["email", true],
    ]);
    expect(passwordChecks("Abc", "bu@example.com").some((c) => c.id === "email")).toBe(false);
    expect(passwordChecks("Xx#1SaRi99", "sari@example.com").find((c) => c.id === "email")?.ok).toBe(false);
  });

  it("refuses the email local part case-insensitively", () => {
    expect(emailLocalPart(" Sari.Guru@Example.com ")).toBe("sari.guru");
    expect(passwordError("Q#1SARI.GURUx", "sari.guru@example.com")).toBe(PASSWORD_EMAIL_ERROR);
    expect(passwordError("Q#1Sari-Gurux", "sari.guru@example.com")).toBeNull();
    // A space is not a symbol.
    expect(passwordError("Abcdefg 12")).toMatch(/simbol/);
  });
});

describe("password character classes match the backend (review L-1)", () => {
  const check = (pw: string) => Object.fromEntries(passwordChecks(pw).map((c) => [c.id, c.ok]));

  it("counts only Nd as a digit; other numerics such as ² and ½ are symbols", () => {
    expect(check("Abcdefghi²")).toMatchObject({ digit: false, symbol: true });
    expect(check("Abcdefghi½")).toMatchObject({ digit: false, symbol: true });
    expect(passwordError("Abcdefgh²½")).toBe("Kata sandi harus memuat angka.");
    expect(passwordError("Abcdefgh1²")).toBeNull();
    // Arabic-Indic digit (Nd) is a digit, not a symbol.
    expect(check("Abcdefgh\u0663#")).toMatchObject({ digit: true, symbol: true });
  });

  it("treats Go unicode.IsSpace runes as whitespace, never as a symbol", () => {
    for (const ws of ["\u00a0", " ", "\t", "\u0085", "\u2003", "\u3000"]) {
      expect(check(`Abcdefgh1${ws}`).symbol, `U+${ws.codePointAt(0)!.toString(16)}`).toBe(false);
    }
    expect(passwordError("Abcdef 12\u00a0x")).toMatch(/simbol/);
    // U+FEFF is not whitespace in Go, so it counts as a symbol (JS \s would say whitespace).
    expect(check("Abcdefgh1\ufeff").symbol).toBe(true);
  });

  it("uses the part before the last @ like the backend", () => {
    expect(emailLocalPart('"a@b"@example.com')).toBe('"a@b"');
    expect(emailLocalPart("noatsign")).toBe("noatsign");
  });

  it("uses wording that does not imply ASCII-only letters or digits", () => {
    const labels = passwordChecks("").map((c) => c.label).join(" ");
    expect(labels).not.toMatch(/a–z|A–Z|0–9/);
  });
});

describe("Indonesian mobile phone (TT-034)", () => {
  it("normalises 08…, 628… and +628… to +628…", () => {
    expect(normalizeIndonesianMobile("081234567890")).toBe("+6281234567890");
    expect(normalizeIndonesianMobile("6281234567890")).toBe("+6281234567890");
    expect(normalizeIndonesianMobile(" +62 812-3456-7890 ")).toBe("+6281234567890");
    expect(normalizeIndonesianMobile("(0812) 3456.7890")).toBe("+6281234567890");
  });

  it("accepts 10–13 digits in the national form only", () => {
    expect(isValidIndonesianMobile("0812345678")).toBe(true); // 10
    expect(isValidIndonesianMobile("0812345678901")).toBe(true); // 13
    expect(isValidIndonesianMobile("081234567")).toBe(false); // 9
    expect(isValidIndonesianMobile("08123456789012")).toBe(false); // 14
    expect(isValidIndonesianMobile("+62812345678901")).toBe(true); // 13 national
    expect(isValidIndonesianMobile("+628123456789012")).toBe(false); // 14 national
  });

  it("refuses landlines, other countries and letters", () => {
    for (const v of ["0215551234", "+6221555123", "+6581234567", "0812abc4567", "812345678", ""]) expect(isValidIndonesianMobile(v), v).toBe(false);
  });
});

describe("bookingMaxDate (TT-032)", () => {
  it("adds one calendar month in Asia/Jakarta, clamped to the month end", () => {
    expect(bookingMaxDate(new Date("2026-12-02T03:00:00Z"))).toBe("2027-01-02");
    // 2027-01-30 20:00 UTC is already Jan 31 in Jakarta → Feb 28.
    expect(bookingMaxDate(new Date("2027-01-30T20:00:00Z"))).toBe("2027-02-28");
    expect(bookingMaxDate(new Date("2028-01-31T05:00:00Z"))).toBe("2028-02-29");
    expect(bookingMaxDate(new Date("2027-03-31T05:00:00Z"))).toBe("2027-04-30");
    expect(bookingMaxDate(new Date("2027-12-15T05:00:00Z"))).toBe("2028-01-15");
  });
});
