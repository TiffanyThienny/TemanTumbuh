import { z } from "zod";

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

// Mirrors backend rules: password 8-72 chars with at least one letter and one digit.
const password = z
  .string()
  .min(8, "Kata sandi minimal 8 karakter.")
  .max(72, "Kata sandi maksimal 72 karakter.")
  .regex(/[A-Za-z]/, "Kata sandi harus memuat huruf.")
  .regex(/[0-9]/, "Kata sandi harus memuat angka.");

export const teacherRegisterSchema = z
  .object({
    name: z.string().trim().min(2, "Nama minimal 2 karakter.").max(100, "Nama maksimal 100 karakter."),
    email,
    password,
    confirm_password: z.string().min(1, "Ulangi kata sandi."),
    phone: z
      .string()
      .trim()
      .regex(/^(\+?[0-9]{8,15})?$/, "Nomor telepon belum valid. Contoh: 081234567890")
      .optional()
      .or(z.literal("")),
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
  });
export type TeacherRegisterInput = z.infer<typeof teacherRegisterSchema>;

/** Body actually sent to POST /auth/register/teacher. */
export function toTeacherRegisterBody(v: TeacherRegisterInput) {
  return {
    name: v.name,
    email: v.email,
    password: v.password,
    ...(v.phone ? { phone: v.phone } : {}),
    ...(v.bio ? { bio: v.bio } : {}),
    ...(v.expertise && v.expertise.length ? { expertise: v.expertise } : {}),
  };
}
