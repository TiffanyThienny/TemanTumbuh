"use client";

import Link from "next/link";
import { Icon } from "./icon";
import { SrOnly } from "./sr-only";

/**
 * Sidebar/drawer navigation item. Active state: filled sage pill + bold text + aria-current="page"
 * (never colour only). Collapsed: icon only, label as tooltip and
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
  // TT-045: soft sage pill (white text, 4.5:1) for the active item, as in the reference design.
  const tone = active
    ? "bg-secondary font-bold text-on-secondary shadow-1"
    : "font-semibold text-on-surface-variant hover:bg-surface-variant hover:text-on-surface active:bg-neutral-container";
  return (
    <Link
      href={href}
      onClick={onNavigate}
      aria-current={active ? "page" : undefined}
      title={collapsed ? label : undefined}
      className={`relative flex min-h-11 items-center gap-3 rounded-xl px-3 text-sm transition-colors duration-(--tt-motion-fast) ease-standard ${dark ? "lg:min-h-10 pointer-coarse:min-h-11" : ""} ${tone} ${collapsed ? "justify-center" : ""}`}
    >
      <Icon name={icon} size={20} className="shrink-0" />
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
