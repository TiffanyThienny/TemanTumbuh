"use client";

import Link from "next/link";
import { Icon } from "./icon";
import { SrOnly } from "./sr-only";

/**
 * Sidebar/drawer navigation item. Active state: primaryContainer pill + 4px primary indicator +
 * bold text + aria-current="page" (never colour only). Collapsed: icon only, label as tooltip and
 * accessible name.
 */
export function NavItem({
  href,
  label,
  icon,
  active,
  collapsed = false,
  onNavigate,
  badge,
  dark = false,
}: {
  href: string;
  label: string;
  icon: string;
  active: boolean;
  collapsed?: boolean;
  onNavigate?: () => void;
  /** Optional count shown after the label (e.g. unread). */
  badge?: number;
  /** Dense desktop sidebar style (TT-044); the drawer keeps the default style. */
  dark?: boolean;
}) {
  // TT-044 (revised): warm, light sidebar. Active = soft mustard pill + Forest Green bar + bold text.
  const tone = active
    ? dark
      ? "bg-tertiary-container/55 font-bold text-on-surface before:absolute before:inset-y-2 before:left-0 before:w-1 before:rounded-full before:bg-primary"
      : "bg-primary-container font-bold text-on-primary-container before:absolute before:inset-y-2 before:left-0 before:w-1 before:rounded-full before:bg-primary"
    : dark
      ? "font-semibold text-on-surface-variant hover:bg-surface-variant hover:text-on-surface active:bg-neutral-container"
      : "font-semibold text-on-surface hover:bg-surface-variant active:bg-neutral-container";
  return (
    <Link
      href={href}
      onClick={onNavigate}
      aria-current={active ? "page" : undefined}
      title={collapsed ? label : undefined}
      className={`relative flex min-h-11 items-center gap-3 rounded-lg px-3 text-sm transition-colors duration-(--tt-motion-fast) ease-standard ${dark ? "lg:min-h-10 pointer-coarse:min-h-11" : ""} ${tone} ${collapsed ? "justify-center" : ""}`}
    >
      <Icon name={icon} size={dark ? 20 : 24} className="shrink-0" />
      <span className={collapsed ? "sr-only" : "min-w-0 flex-1 truncate"}>{label}</span>
      {badge && badge > 0 ? (
        <span className={`rounded-full bg-error px-1.5 text-[11px] leading-4 font-semibold text-on-error ${collapsed ? "absolute top-1 right-1" : ""}`}>
          {badge > 99 ? "99+" : badge}
          <SrOnly>belum dibaca</SrOnly>
        </span>
      ) : null}
    </Link>
  );
}
