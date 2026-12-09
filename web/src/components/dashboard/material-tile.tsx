"use client";

import Link from "next/link";
import type { Material } from "@/lib/api/types";
import { resolveFileUrl } from "@/lib/api/client";
import { formatIDR, formatNumber } from "@/lib/format";
import { MATERIAL_TYPE_LABELS } from "@/lib/status";
import { Icon } from "@/components/ui/icon";
import { StatusBadge } from "@/components/ui/badge";

const COVER_TINTS = ["bg-secondary-container", "bg-tertiary-container", "bg-accent-container", "bg-info-container"];

/**
 * Material card for dashboards (TT-045, the "Top Products" row of reference design 4): cover image (or a
 * drawn book when there is none), title, price and sales from the API.
 */
export function MaterialTile({ material: m, href, index = 0 }: { material: Material; href: string; index?: number }) {
  const cover = resolveFileUrl(m.cover_url);
  return (
    <Link
      href={href}
      className="group flex min-w-0 flex-col overflow-hidden rounded-xl border border-border bg-surface shadow-1 transition-shadow duration-(--tt-motion-base) hover:shadow-2"
    >
      <div className={`relative aspect-[2/1] w-full overflow-hidden ${COVER_TINTS[index % COVER_TINTS.length]}`}>
        {cover ? (
          // eslint-disable-next-line @next/next/no-img-element -- covers come from the API storage, sizes vary
          <img src={cover} alt="" className="h-full w-full object-cover transition-transform duration-(--tt-motion-slow) group-hover:scale-[1.03]" />
        ) : (
          <svg viewBox="0 0 160 100" className="h-full w-full" aria-hidden="true">
            <rect x="52" y="22" width="56" height="62" rx="6" className="fill-surface" />
            <rect x="52" y="22" width="10" height="62" rx="3" className="fill-primary" opacity="0.8" />
            <rect x="70" y="36" width="30" height="5" rx="2.5" className="fill-neutral-container" />
            <rect x="70" y="47" width="22" height="5" rx="2.5" className="fill-neutral-container" />
            <circle cx="122" cy="26" r="9" className="fill-surface" opacity="0.6" />
            <circle cx="34" cy="74" r="6" className="fill-surface" opacity="0.6" />
          </svg>
        )}
        <span className="absolute top-3 left-3">
          <StatusBadge domain="material" value={m.status} />
        </span>
      </div>
      <div className="flex flex-1 flex-col gap-0.5 p-3.5">
        <p className="line-clamp-2 font-friendly text-sm leading-5 font-bold break-words">{m.title}</p>
        <p className="text-xs text-muted">
          {m.category?.name ?? "Tanpa kategori"} · {MATERIAL_TYPE_LABELS[m.material_type] ?? m.material_type}
        </p>
        <div className="mt-auto flex items-center justify-between gap-2 pt-2 text-sm">
          <span className="font-bold tabular-nums">{m.price > 0 ? formatIDR(m.price) : m.subscription_eligible ? "Khusus langganan" : formatIDR(0)}</span>
          <span className="inline-flex items-center gap-1 text-muted">
            <Icon name="receipt" size={16} />
            {formatNumber(m.sales_count)} terjual
          </span>
        </div>
      </div>
    </Link>
  );
}
