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
}: {
  href: string;
  label: string;
  icon: string;
  active: boolean;
  collapsed?: boolean;
  onNavigate?: () => void;
  /** Optional count shown after the label (e.g. unread). */
  badge?: number;
}) {
  return (
    <Link
      href={href}
      onClick={onNavigate}
      aria-current={active ? "page" : undefined}
      title={collapsed ? label : undefined}
      className={`relative flex min-h-11 items-center gap-3 rounded-md px-3 text-sm transition-colors duration-(--tt-motion-fast) ease-standard ${
        active
          ? "bg-primary-container font-bold text-on-primary-container before:absolute before:inset-y-2 before:left-0 before:w-1 before:rounded-full before:bg-primary"
          : "font-semibold text-on-surface hover:bg-surface-variant active:bg-neutral-container"
      } ${collapsed ? "justify-center" : ""}`}
    >
      <Icon name={icon} size={24} className="shrink-0" />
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
