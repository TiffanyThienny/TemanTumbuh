// Enum → Indonesian label + tone. Labels follow docs/design/design-system.md §4 "Status badges".
// Enums not listed in the design table are mapped to the closest semantic row
// (reported to temantumbuh-uiux in the handoff).

export type Tone = "neutral" | "neutralOutline" | "warning" | "success" | "error" | "info";
export type StatusIcon = "edit" | "schedule" | "check" | "cancel" | "hidden" | "error" | "timer" | "block" | "undo" | "event" | "task" | "person";

export interface StatusMeta {
  label: string;
  tone: Tone;
  icon: StatusIcon;
}

export type StatusDomain =
  | "material"
  | "payment"
  | "booking"
  | "subscription"
  | "verification"
  | "user"
  | "refund"
  | "commission"
  | "payout"
  | "report";

const MAP: Record<StatusDomain, Record<string, StatusMeta>> = {
  material: {
    DRAFT: { label: "Draf", tone: "neutral", icon: "edit" },
    PENDING: { label: "Menunggu Review", tone: "warning", icon: "schedule" },
    APPROVED: { label: "Disetujui", tone: "success", icon: "check" },
    REJECTED: { label: "Ditolak", tone: "error", icon: "cancel" },
    UNPUBLISHED: { label: "Tidak Tayang", tone: "neutralOutline", icon: "hidden" },
  },
  payment: {
    PENDING: { label: "Menunggu Pembayaran", tone: "warning", icon: "schedule" },
    PAID: { label: "Lunas", tone: "success", icon: "check" },
    FAILED: { label: "Gagal", tone: "error", icon: "error" },
    EXPIRED: { label: "Kedaluwarsa", tone: "neutral", icon: "timer" },
    CANCELLED: { label: "Dibatalkan", tone: "neutral", icon: "block" },
    REFUNDED: { label: "Dikembalikan", tone: "info", icon: "undo" },
  },
  booking: {
    PENDING_PAYMENT: { label: "Menunggu Pembayaran", tone: "warning", icon: "schedule" },
    // Not in the design table: closest semantic row (pending).
    WAITING_CONFIRMATION: { label: "Menunggu Konfirmasi", tone: "warning", icon: "schedule" },
    CONFIRMED: { label: "Terkonfirmasi", tone: "success", icon: "event" },
    // Not in the design table: closest semantic row (rejected).
    REJECTED: { label: "Ditolak", tone: "error", icon: "cancel" },
    CANCELLED: { label: "Dibatalkan", tone: "neutral", icon: "block" },
    COMPLETED: { label: "Selesai", tone: "info", icon: "task" },
    NO_SHOW: { label: "Tidak Hadir", tone: "error", icon: "person" },
    EXPIRED: { label: "Kedaluwarsa", tone: "neutral", icon: "timer" },
  },
  subscription: {
    ACTIVE: { label: "Aktif", tone: "success", icon: "check" },
    EXPIRED: { label: "Berakhir", tone: "neutral", icon: "timer" },
    CANCELLED: { label: "Dibatalkan", tone: "neutral", icon: "block" },
  },
  verification: {
    PENDING: { label: "Menunggu Verifikasi", tone: "warning", icon: "schedule" },
    VERIFIED: { label: "Terverifikasi", tone: "success", icon: "check" },
    REJECTED: { label: "Ditolak", tone: "error", icon: "cancel" },
  },
  user: {
    ACTIVE: { label: "Aktif", tone: "success", icon: "check" },
    SUSPENDED: { label: "Nonaktif", tone: "error", icon: "block" },
  },
  refund: {
    REQUESTED: { label: "Diajukan", tone: "warning", icon: "schedule" },
    APPROVED: { label: "Disetujui", tone: "success", icon: "check" },
    REJECTED: { label: "Ditolak", tone: "error", icon: "cancel" },
    COMPLETED: { label: "Selesai", tone: "info", icon: "undo" },
  },
  commission: {
    PENDING: { label: "Tertunda", tone: "warning", icon: "schedule" },
    EARNED: { label: "Diperoleh", tone: "success", icon: "check" },
    PAID_OUT: { label: "Sudah Dicairkan", tone: "info", icon: "task" },
    VOID: { label: "Batal", tone: "neutral", icon: "block" },
  },
  payout: {
    PENDING: { label: "Menunggu Proses", tone: "warning", icon: "schedule" },
    PROCESSED_SIMULATED: { label: "Diproses (Simulasi)", tone: "info", icon: "task" },
    REJECTED: { label: "Ditolak", tone: "error", icon: "cancel" },
  },
  report: {
    OPEN: { label: "Terbuka", tone: "warning", icon: "schedule" },
    RESOLVED: { label: "Selesai", tone: "success", icon: "check" },
    DISMISSED: { label: "Diabaikan", tone: "neutral", icon: "block" },
  },
};

export function statusMeta(domain: StatusDomain, value: string | null | undefined): StatusMeta {
  if (!value) return { label: "–", tone: "neutral", icon: "block" };
  return MAP[domain][value] ?? { label: value, tone: "neutral", icon: "block" };
}

export function statusOptions(domain: StatusDomain): { value: string; label: string }[] {
  return Object.entries(MAP[domain]).map(([value, m]) => ({ value, label: m.label }));
}

export const TONE_CLASSES: Record<Tone, string> = {
  neutral: "bg-neutral-container text-on-surface",
  neutralOutline: "bg-neutral-container text-on-surface border border-border-strong",
  warning: "bg-warning-container text-on-warning-container",
  success: "bg-success-container text-on-success-container",
  error: "bg-error-container text-on-error-container",
  info: "bg-info-container text-on-info-container",
};

export const MATERIAL_TYPE_LABELS: Record<string, string> = {
  PDF: "PDF",
  VIDEO: "Video",
  AUDIO: "Audio",
  IMAGE: "Gambar",
  WORKSHEET: "Lembar Kerja",
};

export const ORDER_TYPE_LABELS: Record<string, string> = {
  MATERIAL: "Materi",
  SUBSCRIPTION: "Langganan",
  CONSULTATION: "Konsultasi",
};

export const ROLE_LABELS: Record<string, string> = {
  PARENT: "Orang Tua",
  TEACHER: "Guru",
  ADMIN: "Admin",
};

export const LEARNING_CATEGORY_LABELS: Record<string, string> = {
  NUMBER: "Angka",
  LETTER: "Huruf",
  VOCABULARY: "Kosakata",
  OBJECT: "Benda",
};

export const NOTIFICATION_CATEGORY_LABELS: Record<string, string> = {
  PAYMENT: "Pembayaran",
  CONSULTATION: "Konsultasi",
  MATERIAL: "Materi",
  ACCOUNT: "Akun",
  EARNINGS: "Pendapatan",
  ADMIN: "Admin",
  ANNOUNCEMENT: "Pengumuman",
};

export const REPORT_TARGET_LABELS: Record<string, string> = {
  MATERIAL: "Materi",
  BOOKING: "Konsultasi",
  USER: "Pengguna",
  SIMULATION: "Simulasi",
};

// ---------------------------------------------------------------- audit action labels (TT-044)

const AUDIT_OVERRIDES: Record<string, string> = {
  AI_TRIAL_STARTED: "Uji coba AI 3 hari dimulai",
  BROADCAST_SENT: "Pengumuman dikirim",
  PAYOUT_PROCESSED_SIMULATED: "Pencairan diproses (simulasi)",
  ORDER_RECONCILED: "Status pesanan dicocokkan",
  MATERIAL_FEATURED: "Materi dijadikan unggulan",
};

const AUDIT_WORDS: Record<string, string> = {
  TEACHER: "Guru", MATERIAL: "Materi", USER: "Pengguna", PAYOUT: "Pencairan", BOOKING: "Konsultasi",
  CATEGORY: "Kategori", PLAN: "Paket langganan", REFUND: "Refund", REPORT: "Laporan", SERVICE: "Layanan",
  SETTINGS: "Pengaturan", ORDER: "Pesanan", LEARNING: "Konten", CONTENT: "belajar", SIM: "Label", LABEL: "simulasi",
  ADMIN: "", APPROVED: "disetujui", REJECTED: "ditolak", VERIFIED: "diverifikasi", UNPUBLISHED: "diturunkan",
  REPUBLISHED: "ditayangkan lagi", CREATED: "dibuat", UPDATED: "diperbarui", DELETED: "dihapus",
  PROCESSED: "diproses", SIMULATED: "(simulasi)", CANCELLED: "dibatalkan", SUSPENDED: "ditangguhkan",
  UNSUSPENDED: "diaktifkan lagi", ACTIVATED: "diaktifkan", RESOLVED: "diselesaikan", DISMISSED: "diabaikan",
  COMPLETED: "selesai", REQUESTED: "diajukan", FEATURED: "dijadikan unggulan", UNFEATURED: "bukan unggulan lagi",
  RESET: "direset", SENT: "dikirim", PAID: "dibayar", STARTED: "dimulai",
};

/** Readable Indonesian label for an audit action code ("TEACHER_VERIFIED" → "Guru diverifikasi"). */
export function auditActionLabel(code: string | null | undefined): string {
  if (!code) return "Aktivitas";
  const c = code.trim().toUpperCase();
  if (AUDIT_OVERRIDES[c]) return AUDIT_OVERRIDES[c];
  const words = c.split("_").filter(Boolean).map((w) => (w in AUDIT_WORDS ? AUDIT_WORDS[w] : w.toLowerCase()));
  const text = words.filter(Boolean).join(" ").replace(/\s+/g, " ").trim();
  return text ? text.charAt(0).toUpperCase() + text.slice(1) : code;
}

/** Tone of an audit action for the activity list dot (never the only signal: the label says it too). */
export function auditActionTone(code: string | null | undefined): "success" | "error" | "info" {
  const c = (code ?? "").toUpperCase();
  if (/(APPROVED|VERIFIED|REPUBLISHED|ACTIVATED|RESOLVED|COMPLETED|PAID)$/.test(c)) return "success";
  if (/(REJECTED|DELETED|SUSPENDED|UNPUBLISHED|CANCELLED)$/.test(c)) return "error";
  return "info";
}

export const AUDIT_TARGET_LABELS: Record<string, string> = {
  TEACHER: "Guru", USER: "Pengguna", MATERIAL: "Materi", PAYOUT: "Pencairan", ORDER: "Pesanan", BOOKING: "Konsultasi",
  CATEGORY: "Kategori", PLAN: "Paket", REFUND: "Refund", REPORT: "Laporan", SERVICE: "Layanan", SETTINGS: "Pengaturan",
};

/** "Lembar Kerja · Lembar Kerja" → "Lembar Kerja": the type is added only when it says something new. */
export function categoryWithType(category: string | null | undefined, typeLabel: string | null | undefined): string {
  const a = (category ?? "").trim();
  const b = (typeLabel ?? "").trim();
  if (!a) return b || "–";
  if (!b || a.toLowerCase() === b.toLowerCase()) return a;
  return `${a} · ${b}`;
}
