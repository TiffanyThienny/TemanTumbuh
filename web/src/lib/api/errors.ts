export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details: Record<string, string>;

  constructor(status: number, code: string, message: string, details?: Record<string, string>) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.details = details ?? {};
  }
}

const FALLBACK_MESSAGES: Record<string, string> = {
  UNAUTHENTICATED: "Sesi berakhir. Silakan masuk kembali.",
  FORBIDDEN: "Kamu tidak memiliki akses untuk tindakan ini.",
  ACCOUNT_SUSPENDED: "Akun kamu dinonaktifkan. Hubungi admin.",
  TEACHER_NOT_VERIFIED: "Akun kamu belum terverifikasi admin.",
  NOT_FOUND: "Data tidak ditemukan.",
  INVALID_TRANSITION: "Status saat ini tidak mengizinkan tindakan ini. Muat ulang halaman.",
  SLOT_UNAVAILABLE: "Jadwal ini sudah tidak tersedia.",
  LAST_ADMIN: "Admin aktif terakhir tidak dapat dinonaktifkan.",
  EMAIL_TAKEN: "Email sudah terdaftar.",
  SIMULATION_DISABLED: "Simulasi sedang dinonaktifkan.",
  FILE_TOO_LARGE: "Ukuran file melebihi batas.",
  UNSUPPORTED_FILE_TYPE: "Jenis file tidak didukung.",
  VALIDATION_ERROR: "Periksa kembali isian kamu.",
  RATE_LIMITED: "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi.",
  PAYMENT_PROVIDER_ERROR: "Penyedia pembayaran sedang bermasalah. Coba lagi nanti.",
  SERVICE_UNAVAILABLE: "Layanan sedang tidak tersedia. Coba lagi nanti.",
  NETWORK_ERROR: "Periksa koneksi internet kamu.",
};

export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return err.message || FALLBACK_MESSAGES[err.code] || "Terjadi kesalahan.";
  if (err instanceof Error && err.message) return err.message;
  return "Terjadi kesalahan.";
}

export async function toApiError(res: Response): Promise<ApiError> {
  let code = "HTTP_" + res.status;
  let message = "";
  let details: Record<string, string> | undefined;
  try {
    const json = (await res.json()) as { error?: { code?: string; message?: string; details?: Record<string, string> } };
    if (json?.error) {
      code = json.error.code ?? code;
      message = json.error.message ?? "";
      details = json.error.details;
    }
  } catch {
    // non-JSON body
  }
  if (res.status === 413 && code.startsWith("HTTP_")) code = "FILE_TOO_LARGE";
  return new ApiError(res.status, code, message || FALLBACK_MESSAGES[code] || `Terjadi kesalahan (${res.status}).`, details);
}
