import { z } from "zod";

export const MATERIAL_TYPES = ["PDF", "VIDEO", "AUDIO", "IMAGE", "WORKSHEET"] as const;
export const MAX_MATERIAL_PRICE = 10_000_000;

/** Form values are strings (HTML inputs); the schema coerces and mirrors backend rules. */
export const materialFormSchema = z.object({
  title: z.string().trim().min(3, "Judul minimal 3 karakter.").max(150, "Judul maksimal 150 karakter."),
  description: z.string().trim().max(5000, "Deskripsi maksimal 5000 karakter."),
  category_id: z.string().min(1, "Pilih kategori."),
  language: z.enum(["id", "en"], { error: "Pilih bahasa." }),
  material_type: z.enum(MATERIAL_TYPES, { error: "Pilih jenis materi." }),
  price: z.coerce
    .number({ error: "Harga harus berupa angka." })
    .int("Harga harus bilangan bulat (Rupiah tanpa desimal).")
    .min(0, "Harga tidak boleh negatif.")
    .max(MAX_MATERIAL_PRICE, "Harga maksimal Rp 10.000.000."),
  subscription_eligible: z.boolean(),
});

export type MaterialFormInput = z.input<typeof materialFormSchema>;
export type MaterialFormValues = z.output<typeof materialFormSchema>;

// Upload rules from the contract (POST /teacher/materials/{id}/files).
export const FILE_RULES = {
  MAIN: { maxBytes: 50 * 1024 * 1024, mimes: ["application/pdf", "video/mp4", "audio/mpeg", "image/jpeg", "image/png"], accept: ".pdf,.mp4,.mp3,.jpg,.jpeg,.png", hint: "PDF, MP4, MP3, JPG, atau PNG, maksimal 50 MB." },
  PREVIEW: { maxBytes: 10 * 1024 * 1024, mimes: ["application/pdf", "video/mp4", "audio/mpeg", "image/jpeg", "image/png"], accept: ".pdf,.mp4,.mp3,.jpg,.jpeg,.png", hint: "PDF, MP4, MP3, JPG, atau PNG, maksimal 10 MB." },
  COVER: { maxBytes: 2 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp"], accept: ".jpg,.jpeg,.png,.webp", hint: "JPG, PNG, atau WEBP, maksimal 2 MB." },
  PHOTO: { maxBytes: 2 * 1024 * 1024, mimes: ["image/jpeg", "image/png", "image/webp"], accept: ".jpg,.jpeg,.png,.webp", hint: "JPG, PNG, atau WEBP, maksimal 2 MB." },
  VERIFICATION: { maxBytes: 5 * 1024 * 1024, mimes: ["application/pdf", "image/jpeg", "image/png"], accept: ".pdf,.jpg,.jpeg,.png", hint: "PDF, JPG, atau PNG, maksimal 5 MB." },
} as const;

export type FileRuleKey = keyof typeof FILE_RULES;

/** Client-side pre-check; the backend sniffs MIME types and is authoritative. */
export function validateFile(file: File, rule: FileRuleKey): string | null {
  const r = FILE_RULES[rule];
  if (file.size > r.maxBytes) return `Ukuran file terlalu besar. ${r.hint}`;
  if (file.type && !(r.mimes as readonly string[]).includes(file.type)) return `Jenis file tidak didukung. ${r.hint}`;
  return null;
}
