/**
 * Indonesian mobile number (TT-034), mirrored from the backend for UX only.
 * Accepted prefixes: `08…`, `+628…`, `628…`. Length: 10–13 digits in the national `08…` form
 * (so 9–12 digits after the country code 62). Spaces, dashes, dots and parentheses are ignored.
 * Normalised to `+628…`, like the backend.
 */

export const PHONE_HINT = "Opsional. Nomor HP Indonesia, contoh: 081234567890 atau +6281234567890.";
export const PHONE_ERROR = "Nomor HP belum valid. Gunakan nomor Indonesia 08…, 628… atau +628… (10–13 digit).";

/** Removes separators people commonly type. */
export function compactPhone(raw: string): string {
  return raw.trim().replace(/[\s.\-()]/g, "");
}

/** `+628…` for a valid Indonesian mobile number, otherwise null. */
export function normalizeIndonesianMobile(raw: string): string | null {
  const s = compactPhone(raw);
  let rest: string; // digits after the leading 0 of the national form, starting with 8
  if (s.startsWith("+62")) rest = s.slice(3);
  else if (s.startsWith("62")) rest = s.slice(2);
  else if (s.startsWith("0")) rest = s.slice(1);
  else return null;
  if (!/^8\d+$/.test(rest)) return null;
  const nationalLength = rest.length + 1; // the "0" of 08…
  if (nationalLength < 10 || nationalLength > 13) return null;
  return `+62${rest}`;
}

export function isValidIndonesianMobile(raw: string): boolean {
  return normalizeIndonesianMobile(raw) !== null;
}
