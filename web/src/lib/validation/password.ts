/**
 * Password policy (TT-034), mirrored from the backend for UX only. The backend is the authority:
 * a 422 `VALIDATION_ERROR` with `details.password` / `details.new_password` is always shown too.
 *
 * - 10–72 bytes (UTF-8, like bcrypt);
 * - at least one lowercase letter, one uppercase letter, one digit and one symbol;
 * - must not contain the email local part (case-insensitive) when that part is ≥ 3 characters.
 *
 * Character classes match the backend (`backend/internal/app/auth_verify.go`, `passwordPolicy`):
 * - lowercase = Go `unicode.IsLower` (Ll), uppercase = `unicode.IsUpper` (Lu);
 * - digit = Go `unicode.IsDigit` (Nd only: `²`, `½`, `Ⅻ` are not digits);
 * - whitespace = Go `unicode.IsSpace`. JS `\s` differs at the edges (it includes U+FEFF and
 *   excludes U+0085), so the set is spelled out instead: U+0009–U+000D, U+0020, U+0085, U+00A0,
 *   U+1680, U+2000–U+200A, U+2028, U+2029, U+202F, U+205F, U+3000 (the Unicode White_Space set);
 * - symbol = anything that is not a letter, an Nd digit or whitespace (so `²`, `½` count as symbols).
 * Remaining known difference: Go `strings.ToLower` and JS `toLowerCase` differ for a few runes such
 * as `İ`; the server's 422 is shown in that case.
 */

export const PASSWORD_MIN_BYTES = 10;
export const PASSWORD_MAX_BYTES = 72;

export type PasswordRuleId = "length" | "lower" | "upper" | "digit" | "symbol" | "email";

export interface PasswordCheck {
  id: PasswordRuleId;
  /** Checklist text. */
  label: string;
  ok: boolean;
}

const LOWER = /\p{Ll}/u;
const UPPER = /\p{Lu}/u;
const DIGIT = /\p{Nd}/u;
// Whitespace part = Go `unicode.IsSpace`, spelled out (see above).
const SYMBOL = /[^\p{L}\p{Nd}\u{9}-\u{D}\u{20}\u{85}\u{A0}\u{1680}\u{2000}-\u{200A}\u{2028}\u{2029}\u{202F}\u{205F}\u{3000}]/u;

export function byteLength(s: string): number {
  return new TextEncoder().encode(s).length;
}

/** Like the backend: trimmed, lowercased, everything before the last "@" (the whole value when there is no "@"). */
export function emailLocalPart(email: string | undefined | null): string {
  const e = (email ?? "").trim().toLowerCase();
  const at = e.lastIndexOf("@");
  return at >= 0 ? e.slice(0, at) : e;
}

/** True when the email rule applies (local part of at least 3 characters). */
export function emailRuleApplies(email: string | undefined | null): boolean {
  return [...emailLocalPart(email)].length >= 3;
}

function containsEmailLocalPart(password: string, email: string | undefined | null): boolean {
  if (!emailRuleApplies(email)) return false;
  return password.toLowerCase().includes(emailLocalPart(email));
}

/** Every rule with its state, for the live checklist. The email rule is listed only when it applies. */
export function passwordChecks(password: string, email?: string | null): PasswordCheck[] {
  const bytes = byteLength(password);
  const checks: PasswordCheck[] = [
    { id: "length", label: `${PASSWORD_MIN_BYTES}–${PASSWORD_MAX_BYTES} karakter`, ok: bytes >= PASSWORD_MIN_BYTES && bytes <= PASSWORD_MAX_BYTES },
    { id: "lower", label: "Huruf kecil", ok: LOWER.test(password) },
    { id: "upper", label: "Huruf besar", ok: UPPER.test(password) },
    { id: "digit", label: "Angka", ok: DIGIT.test(password) },
    { id: "symbol", label: "Simbol, misalnya ! ? # @ _", ok: SYMBOL.test(password) },
  ];
  if (emailRuleApplies(email)) {
    checks.push({ id: "email", label: "Tidak memuat nama email kamu (bagian sebelum @)", ok: password.length > 0 && !containsEmailLocalPart(password, email) });
  }
  return checks;
}

/** First problem with the password itself (no email), as a field error; null when it passes. */
export function passwordShapeError(password: string): string | null {
  const bytes = byteLength(password);
  if (bytes < PASSWORD_MIN_BYTES) return `Kata sandi minimal ${PASSWORD_MIN_BYTES} karakter.`;
  if (bytes > PASSWORD_MAX_BYTES) return `Kata sandi terlalu panjang (maksimal ${PASSWORD_MAX_BYTES} karakter; huruf beraksen dan emoji dihitung lebih dari satu).`;
  if (!LOWER.test(password)) return "Kata sandi harus memuat huruf kecil.";
  if (!UPPER.test(password)) return "Kata sandi harus memuat huruf besar.";
  if (!DIGIT.test(password)) return "Kata sandi harus memuat angka.";
  if (!SYMBOL.test(password)) return "Kata sandi harus memuat simbol, misalnya ! ? # @ _.";
  return null;
}

export const PASSWORD_EMAIL_ERROR = "Kata sandi tidak boleh memuat nama email kamu (bagian sebelum @).";

/** Full check including the email rule. */
export function passwordError(password: string, email?: string | null): string | null {
  return passwordShapeError(password) ?? (containsEmailLocalPart(password, email) ? PASSWORD_EMAIL_ERROR : null);
}

/** Short hint shown under a new-password field. */
export const PASSWORD_HINT = "Minimal 10 karakter, dengan huruf kecil, huruf besar, angka dan simbol.";
