export interface NavItem {
  href: string;
  label: string;
  icon: string;
}

export interface NavSection {
  /** Section label shown above the items (omitted for the first, ungrouped section). */
  label?: string;
  items: NavItem[];
}

/**
 * Only routes that exist under `src/app/teacher/**` and `src/app/admin/**` are listed here
 * (nav.test.ts checks this), so no menu entry leads to an empty page.
 */
export const TEACHER_NAV_SECTIONS: NavSection[] = [
  {
    items: [
      { href: "/teacher/dashboard", label: "Dasbor", icon: "dashboard" },
      { href: "/teacher/materials", label: "Materi", icon: "book" },
      { href: "/teacher/consultations", label: "Konsultasi", icon: "chat" },
      { href: "/teacher/schedule", label: "Jadwal", icon: "calendar" },
      { href: "/teacher/earnings", label: "Pendapatan", icon: "wallet" },
    ],
  },
  {
    label: "Akun",
    items: [
      { href: "/teacher/notifications", label: "Notifikasi", icon: "bell" },
      { href: "/teacher/profile", label: "Profil", icon: "user" },
    ],
  },
];

/**
 * Admin order (TT-020): Dasbor, Pengguna, Materi, Marketplace (transaksi, langganan, kategori),
 * Operasional (laporan, konsultasi, notifikasi), Sistem (log audit, pengaturan).
 */
export const ADMIN_NAV_SECTIONS: NavSection[] = [
  { items: [{ href: "/admin/dashboard", label: "Dasbor", icon: "dashboard" }] },
  {
    label: "Pengguna",
    items: [
      { href: "/admin/users", label: "Pengguna", icon: "users" },
      { href: "/admin/teachers", label: "Guru", icon: "shield" },
    ],
  },
  {
    label: "Materi",
    items: [
      { href: "/admin/materials", label: "Materi", icon: "book" },
      { href: "/admin/content", label: "Konten Belajar", icon: "sparkle" },
    ],
  },
  {
    label: "Marketplace",
    items: [
      { href: "/admin/transactions", label: "Transaksi", icon: "receipt" },
      { href: "/admin/subscriptions", label: "Langganan", icon: "card" },
      { href: "/admin/categories", label: "Kategori", icon: "tag" },
    ],
  },
  {
    label: "Operasional",
    items: [
      { href: "/admin/reports", label: "Laporan", icon: "chart" },
      { href: "/admin/consultations", label: "Konsultasi", icon: "chat" },
      { href: "/admin/notifications", label: "Notifikasi", icon: "bell" },
    ],
  },
  {
    label: "Sistem",
    items: [
      { href: "/admin/audit-logs", label: "Log Audit", icon: "history" },
      { href: "/admin/settings", label: "Pengaturan", icon: "settings" },
    ],
  },
];

/** Flat lists (kept for existing callers and tests). */
export const TEACHER_NAV: NavItem[] = TEACHER_NAV_SECTIONS.flatMap((s) => s.items);
export const ADMIN_NAV: NavItem[] = ADMIN_NAV_SECTIONS.flatMap((s) => s.items);

export function isActive(pathname: string, href: string): boolean {
  return pathname === href || pathname.startsWith(href + "/");
}

/** Label of the section the current path belongs to (used as the header title). */
export function currentNavLabel(pathname: string, items: NavItem[]): string | undefined {
  return items.find((i) => isActive(pathname, i.href))?.label;
}
