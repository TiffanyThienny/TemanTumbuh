import { z } from "zod";

export const reasonSchema = z.object({
  reason: z.string().trim().min(3, "Alasan minimal 3 karakter.").max(1000, "Alasan maksimal 1000 karakter."),
});

/** Consultation chat message (TT-031): trimmed, 1–2000 characters, as the backend enforces. */
export const CHAT_MESSAGE_MAX = 2000;
export const chatMessageSchema = z.object({
  body: z.string().trim().min(1, "Pesan tidak boleh kosong.").max(CHAT_MESSAGE_MAX, `Pesan maksimal ${CHAT_MESSAGE_MAX} karakter.`),
});

export const serviceSchema = z.object({
  title: z.string().trim().min(3, "Judul minimal 3 karakter.").max(150, "Judul maksimal 150 karakter."),
  description: z.string().trim().max(2000, "Deskripsi maksimal 2000 karakter."),
  duration_minutes: z.coerce.number().int("Durasi harus bilangan bulat.").min(15, "Durasi minimal 15 menit.").max(180, "Durasi maksimal 180 menit."),
  price: z.coerce.number().int("Harga harus bilangan bulat.").min(0, "Harga tidak boleh negatif.").max(10_000_000, "Harga maksimal Rp 10.000.000."),
});

export const teacherProfileSchema = z.object({
  bio: z.string().trim().max(2000, "Bio maksimal 2000 karakter."),
  expertise: z.array(z.string().trim().min(1)).max(10, "Maksimal 10 keahlian."),
  languages: z.array(z.string().trim().min(1)).max(10, "Maksimal 10 bahasa."),
  qualifications: z.string().trim().max(2000, "Kualifikasi maksimal 2000 karakter."),
});

export const verificationSchema = z.object({
  note: z.string().trim().min(3, "Catatan minimal 3 karakter.").max(1000, "Catatan maksimal 1000 karakter."),
});

export const categorySchema = z.object({
  type: z.enum(["MARKETPLACE", "LEARNING"]),
  code: z.string().trim().max(50).optional().or(z.literal("")),
  name: z.string().trim().min(2, "Nama minimal 2 karakter.").max(100, "Nama maksimal 100 karakter."),
  slug: z
    .string()
    .trim()
    .min(2, "Slug minimal 2 karakter.")
    .max(100)
    .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/, "Slug hanya huruf kecil, angka, dan tanda hubung. Contoh: lembar-kerja"),
  sort_order: z.coerce.number().int().min(0, "Urutan minimal 0."),
  is_active: z.boolean(),
});

const optText = z.string().trim().max(500).optional().or(z.literal(""));

export const learningContentSchema = z.object({
  category_code: z.enum(["NUMBER", "LETTER", "VOCABULARY", "OBJECT"]),
  key: z.string().trim().min(1, "Key wajib diisi.").max(50).regex(/^[a-z0-9_-]+$/i, "Key hanya huruf, angka, _ atau -."),
  display: z.string().trim().min(1, "Tampilan wajib diisi.").max(50),
  quantity: z.union([z.literal(""), z.coerce.number().int().min(0, "Jumlah minimal 0.").max(100, "Jumlah maksimal 100.")]).optional(),
  emoji: z.string().trim().max(16).optional().or(z.literal("")),
  image_url: z.string().trim().max(500).optional().or(z.literal("")),
  word_id: optText,
  word_en: optText,
  sentence_id: optText,
  sentence_en: optText,
  audio_text_id: optText,
  audio_text_en: optText,
  sort_order: z.coerce.number().int().min(0),
  is_active: z.boolean(),
});

export const planSchema = z.object({
  name: z.string().trim().min(2, "Nama minimal 2 karakter.").max(100),
  description: z.string().trim().max(2000),
  price: z.coerce.number().int("Harga harus bilangan bulat.").min(0, "Harga tidak boleh negatif."),
  duration_days: z.coerce.number().int().min(1, "Durasi minimal 1 hari.").max(3660, "Durasi terlalu panjang."),
  benefits: z.array(z.string().trim().min(1)).max(20, "Maksimal 20 manfaat."),
  is_active: z.boolean(),
});

export const settingsSchema = z.object({
  commission_rate_bps: z.coerce.number().int("Harus bilangan bulat.").min(0, "Minimal 0.").max(10000, "Maksimal 10000 (100%)."),
  booking_hold_minutes: z.coerce.number().int("Harus bilangan bulat.").min(5, "Minimal 5 menit.").max(1440, "Maksimal 1440 menit."),
  gesture_simulation_enabled: z.boolean(),
  object_simulation_enabled: z.boolean(),
});

export const simulationLabelSchema = z.object({
  kind: z.enum(["GESTURE", "OBJECT"]),
  label: z.string().trim().min(1, "Label wajib diisi.").max(50),
  learning_content_id: z.string().min(1, "Pilih konten belajar."),
  is_active: z.boolean(),
});

export const broadcastSchema = z.object({
  audience: z.enum(["PARENT", "TEACHER", "ALL"]),
  title: z.string().trim().min(3, "Judul minimal 3 karakter.").max(120, "Judul maksimal 120 karakter."),
  body: z.string().trim().min(3, "Isi minimal 3 karakter.").max(1000, "Isi maksimal 1000 karakter."),
});

export const resolveReportSchema = z.object({
  status: z.enum(["RESOLVED", "DISMISSED"]),
  resolution: z.string().trim().min(3, "Catatan minimal 3 karakter.").max(1000),
});
