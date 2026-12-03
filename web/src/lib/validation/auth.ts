import { z } from "zod";
import { PASSWORD_EMAIL_ERROR, passwordError, passwordShapeError } from "./password";
import { PHONE_ERROR, isValidIndonesianMobile, normalizeIndonesianMobile } from "./phone";

/** True when only the email rule fails (the shape rules are reported on their own). */
function passwordContainsEmail(password: string, email: string): boolean {
  return passwordShapeError(password) === null && passwordError(password, email) === PASSWORD_EMAIL_ERROR;
}

const email = z
  .string()
  .trim()
  .min(1, "Email wajib diisi.")
  .pipe(z.email("Email belum valid. Contoh: nama@email.com"));

export const loginSchema = z.object({
  email,
  password: z.string().min(1, "Kata sandi wajib diisi."),
});
export type LoginInput = z.infer<typeof loginSchema>;

// Mirrors the backend password policy (TT-034) for UX only; see ./password.ts.
// The email rule needs the email too, so it runs as an object-level refinement on the form schema.
export const newPassword = z.string().superRefine((v, ctx) => {
  const msg = passwordShapeError(v);
  if (msg) ctx.addIssue({ code: "custom", message: msg });
});

const phone = z
  .string()
  .trim()
  .refine((v) => v === "" || isValidIndonesianMobile(v), PHONE_ERROR)
  .optional();

export const teacherRegisterSchema = z
  .object({
    name: z.string().trim().min(2, "Nama minimal 2 karakter.").max(100, "Nama maksimal 100 karakter."),
    email,
    password: newPassword,
    confirm_password: z.string().min(1, "Ulangi kata sandi."),
    phone,
    bio: z.string().trim().max(2000, "Bio maksimal 2000 karakter.").optional().or(z.literal("")),
    expertise: z.array(z.string().trim().min(1)).max(10, "Maksimal 10 keahlian.").optional(),
    terms: z.literal(true, { error: "Setujui syarat dan ketentuan untuk melanjutkan." }),
  })
  .refine((v) => v.password === v.confirm_password, {
    path: ["confirm_password"],
    message: "Kata sandi tidak sama.",
    // Timing only (TT-020): run the check as soon as a confirmation has been typed, even while
    // other fields (name, terms, …) are still invalid. Without `when`, zod skips object-level
    // refinements until every field passes. The rule itself (must equal) is unchanged.
    when(payload) {
      const v = payload.value as { password?: unknown; confirm_password?: unknown } | null | undefined;
      return typeof v?.password === "string" && typeof v?.confirm_password === "string" && v.confirm_password.length > 0;
    },
  })
  .refine((v) => !passwordContainsEmail(v.password, v.email), {
    path: ["password"],
    message: PASSWORD_EMAIL_ERROR,
    // Same timing as above: check as soon as both values are present, even with other fields invalid.
    when(payload) {
      const v = payload.value as { password?: unknown; email?: unknown } | null | undefined;
      return typeof v?.password === "string" && typeof v?.email === "string" && v.password.length > 0;
    },
  });
export type TeacherRegisterInput = z.infer<typeof teacherRegisterSchema>;

/** Body actually sent to POST /auth/register/teacher. */
export function toTeacherRegisterBody(v: TeacherRegisterInput) {
  return {
    name: v.name,
    email: v.email,
    password: v.password,
    ...(v.phone ? { phone: normalizeIndonesianMobile(v.phone) ?? v.phone } : {}),
    ...(v.bio ? { bio: v.bio } : {}),
    ...(v.expertise && v.expertise.length ? { expertise: v.expertise } : {}),
  };
}
