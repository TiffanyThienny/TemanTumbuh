import { describe, expect, it } from "vitest";
import { loginSchema, teacherRegisterSchema, toTeacherRegisterBody } from "./auth";
import { PASSWORD_EMAIL_ERROR } from "./password";
import { PHONE_ERROR } from "./phone";
import { availabilityRuleSchema, availabilitySchema } from "./availability";
import { materialFormSchema, validateFile } from "./material";
import { safeParseForm } from "./util";

describe("loginSchema", () => {
  it("accepts a valid email and password (trimmed email)", () => {
    const r = loginSchema.safeParse({ email: "  guru@example.com ", password: "x" });
    expect(r.success).toBe(true);
    if (r.success) expect(r.data.email).toBe("guru@example.com");
  });

  it("rejects empty and malformed emails with Indonesian messages", () => {
    expect(safeParseForm(loginSchema, { email: "", password: "x" })).toEqual({
      ok: false,
      errors: { email: "Email wajib diisi." },
    });
    const bad = safeParseForm(loginSchema, { email: "bukan-email", password: "" });
    expect(bad.ok).toBe(false);
    if (!bad.ok) {
      expect(bad.errors.email).toMatch(/Email belum valid/);
      expect(bad.errors.password).toBe("Kata sandi wajib diisi.");
    }
  });
});

describe("teacherRegisterSchema", () => {
  const valid = {
    name: "Bu Sari",
    email: "sari@example.com",
    password: "Rahasia#123",
    confirm_password: "Rahasia#123",
    phone: "",
    bio: "",
    terms: true as const,
  };

  it("accepts a valid registration and builds the API body without empty optionals", () => {
    const r = teacherRegisterSchema.safeParse(valid);
    expect(r.success).toBe(true);
    if (r.success) {
      expect(toTeacherRegisterBody(r.data)).toEqual({ name: "Bu Sari", email: "sari@example.com", password: "Rahasia#123" });
    }
  });

  it("enforces the password policy (TT-034)", () => {
    const pw = (password: string) => safeParseForm(teacherRegisterSchema, { ...valid, password, confirm_password: password });
    const err = (password: string) => {
      const r = pw(password);
      return r.ok ? null : r.errors.password;
    };
    expect(err("Ab#12")).toBe("Kata sandi minimal 10 karakter.");
    expect(err("Ab#1".repeat(19))).toMatch(/terlalu panjang/);
    expect(err("ABCDEF#123")).toBe("Kata sandi harus memuat huruf kecil.");
    expect(err("abcdef#123")).toBe("Kata sandi harus memuat huruf besar.");
    expect(err("Abcdefg#hi")).toBe("Kata sandi harus memuat angka.");
    expect(err("Abcdefg123")).toBe("Kata sandi harus memuat simbol, misalnya ! ? # @ _.");
    expect(pw("Abcdefg#12").ok).toBe(true);
  });

  it("refuses a password that contains the email local part (case-insensitive, >= 3 chars)", () => {
    const r = safeParseForm(teacherRegisterSchema, { ...valid, password: "X#1SARIabc", confirm_password: "X#1SARIabc" });
    expect(!r.ok && r.errors.password).toBe(PASSWORD_EMAIL_ERROR);
    // Local part shorter than 3 characters: the rule does not apply.
    const short = safeParseForm(teacherRegisterSchema, { ...valid, email: "bu@example.com", password: "Xbu#12345a", confirm_password: "Xbu#12345a" });
    expect(short.ok).toBe(true);
    // Reported even while other fields are still invalid.
    const early = safeParseForm(teacherRegisterSchema, { name: "", email: "sari@example.com", password: "X#1sariabc", confirm_password: "", terms: false });
    expect(!early.ok && early.errors.password).toBe(PASSWORD_EMAIL_ERROR);
  });

  it("rejects mismatched confirmation", () => {
    expect(safeParseForm(teacherRegisterSchema, { ...valid, confirm_password: "Lain#12345" })).toEqual({
      ok: false,
      errors: { confirm_password: "Kata sandi tidak sama." },
    });
  });

  it("reports a confirmation mismatch even while other fields are still invalid", () => {
    // Only password + confirmation filled in: name, email and terms are still invalid.
    const r = safeParseForm(teacherRegisterSchema, { name: "", email: "", password: "Rahasia#123", confirm_password: "Rahasia#12", terms: false });
    expect(r.ok).toBe(false);
    if (!r.ok) {
      expect(r.errors.confirm_password).toBe("Kata sandi tidak sama.");
      expect(r.errors.name).toBeDefined();
      expect(r.errors.terms).toBeDefined();
    }
  });

  it("does not report a mismatch before a confirmation is typed, nor when both match", () => {
    const empty = safeParseForm(teacherRegisterSchema, { ...valid, name: "", confirm_password: "" });
    expect(!empty.ok && empty.errors.confirm_password).toBe("Ulangi kata sandi.");
    const same = safeParseForm(teacherRegisterSchema, { ...valid, name: "", terms: false });
    expect(!same.ok && same.errors.confirm_password).toBeUndefined();
  });

  it("rejects bad phone and unaccepted terms", () => {
    const r = safeParseForm(teacherRegisterSchema, { ...valid, phone: "12ab", terms: false });
    expect(r.ok).toBe(false);
    if (!r.ok) {
      expect(r.errors.phone).toBe(PHONE_ERROR);
      expect(r.errors.terms).toMatch(/Setujui syarat/);
    }
  });

  it("validates an Indonesian mobile phone and sends it normalised to +628…", () => {
    for (const phone of ["0812-3456-7890", "+6281234567890", "6281234567890", "0812 345 678"]) {
      const r = teacherRegisterSchema.safeParse({ ...valid, phone });
      expect(r.success, phone).toBe(true);
    }
    const r = teacherRegisterSchema.safeParse({ ...valid, phone: "0812-3456-7890" });
    if (r.success) expect(toTeacherRegisterBody(r.data).phone).toBe("+6281234567890");
    for (const phone of ["021345678", "0712345678", "081234567", "08123456789012", "+6181234567890"]) {
      const bad = safeParseForm(teacherRegisterSchema, { ...valid, phone });
      expect(!bad.ok && bad.errors.phone, phone).toBe(PHONE_ERROR);
    }
  });
});

// Original materialFormSchema and availability tests, restored from git HEAD by the main session (TT-034).
describe("materialFormSchema", () => {
  const valid = {
    title: "Belajar Huruf",
    description: "",
    category_id: "cat-1",
    language: "id",
    material_type: "PDF",
    price: "15000",
    subscription_eligible: false,
  };

  it("coerces price strings to integers", () => {
    const r = materialFormSchema.safeParse(valid);
    expect(r.success).toBe(true);
    if (r.success) expect(r.data.price).toBe(15000);
  });

  it("rejects short titles, decimals, negatives, too-high prices and unknown enums", () => {
    const e = (v: object) => {
      const r = safeParseForm(materialFormSchema, { ...valid, ...v });
      return r.ok ? {} : r.errors;
    };
    expect(e({ title: "ab" }).title).toBe("Judul minimal 3 karakter.");
    expect(e({ price: "1500.5" }).price).toMatch(/bilangan bulat/);
    expect(e({ price: "-1" }).price).toBe("Harga tidak boleh negatif.");
    expect(e({ price: "10000001" }).price).toBe("Harga maksimal Rp 10.000.000.");
    expect(e({ price: "abc" }).price).toBeDefined();
    expect(e({ material_type: "ZIP" }).material_type).toBe("Pilih jenis materi.");
    expect(e({ language: "fr" }).language).toBe("Pilih bahasa.");
    expect(e({ category_id: "" }).category_id).toBe("Pilih kategori.");
  });

  it("validateFile checks size and MIME type", () => {
    const pdf = new File(["x"], "a.pdf", { type: "application/pdf" });
    expect(validateFile(pdf, "MAIN")).toBeNull();
    expect(validateFile(pdf, "COVER")).toMatch(/Jenis file tidak didukung/);
    const big = new File(["x"], "c.png", { type: "image/png" });
    Object.defineProperty(big, "size", { value: 3 * 1024 * 1024 });
    expect(validateFile(big, "COVER")).toMatch(/Ukuran file terlalu besar/);
  });
});

describe("availability schemas", () => {
  it("accepts a valid rule and rejects malformed or reversed times", () => {
    expect(availabilityRuleSchema.safeParse({ weekday: 1, start_time: "09:00", end_time: "10:00" }).success).toBe(true);
    const fmt = safeParseForm(availabilityRuleSchema, { weekday: 1, start_time: "9:00", end_time: "24:00" });
    expect(!fmt.ok && fmt.errors.start_time).toMatch(/Format jam HH:MM/);
    expect(!fmt.ok && fmt.errors.end_time).toMatch(/Format jam HH:MM/);
    const reversed = safeParseForm(availabilityRuleSchema, { weekday: 1, start_time: "10:00", end_time: "09:00" });
    expect(!reversed.ok && reversed.errors.end_time).toBe("Jam selesai harus setelah jam mulai.");
    const equal = safeParseForm(availabilityRuleSchema, { weekday: 1, start_time: "10:00", end_time: "10:00" });
    expect(equal.ok).toBe(false);
    expect(availabilityRuleSchema.safeParse({ weekday: 7, start_time: "09:00", end_time: "10:00" }).success).toBe(false);
  });

  it("flags overlapping rules on the same weekday only", () => {
    const r = safeParseForm(availabilitySchema, {
      rules: [
        { weekday: 1, start_time: "09:00", end_time: "11:00" },
        { weekday: 1, start_time: "10:30", end_time: "12:00" },
        { weekday: 2, start_time: "10:30", end_time: "12:00" },
      ],
    });
    expect(r.ok).toBe(false);
    if (!r.ok) {
      expect(r.errors).toEqual({ "rules.1.start_time": "Waktu bertumpuk dengan aturan lain di hari yang sama." });
    }
  });

  it("allows back-to-back rules (end == next start) and an empty list", () => {
    expect(
      availabilitySchema.safeParse({
        rules: [
          { weekday: 3, start_time: "13:00", end_time: "14:00" },
          { weekday: 3, start_time: "09:00", end_time: "13:00" },
        ],
      }).success,
    ).toBe(true);
    expect(availabilitySchema.safeParse({ rules: [] }).success).toBe(true);
  });
});

// TT-034 slice W: extra validateFile coverage.
describe("validateFile", () => {
  it("checks size and MIME type per rule", () => {
    expect(validateFile(new File(["x"], "a.pdf", { type: "application/pdf" }), "MAIN")).toBeNull();
    expect(validateFile(new File(["x"], "a.gif", { type: "image/gif" }), "COVER")).toMatch(/Jenis file tidak didukung/);
    const big = new File(["x"], "c.png", { type: "image/png" });
    Object.defineProperty(big, "size", { value: 3 * 1024 * 1024 });
    expect(validateFile(big, "COVER")).toMatch(/Ukuran file terlalu besar/);
  });
});
