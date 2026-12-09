"use client";

import type { ReactNode } from "react";

export interface Column<T> {
  key: string;
  header: string;
  cell: (row: T) => ReactNode;
  align?: "left" | "right";
  /** Hide on stacked mobile cards. */
  hideOnMobile?: boolean;
}

/**
 * Dashboard table (design-system §4 Tables).
 * - `layout="stack"` (default): below 768px each row becomes a stacked card (no horizontal scroll
 *   for primary information); from 768px a table that scrolls horizontally inside its own
 *   container when the columns do not fit, so the page itself never overflows.
 * - `layout="scroll"`: always a table, scrolling horizontally inside the container on small screens.
 */
export function DataTable<T>({
  columns,
  rows,
  rowKey,
  caption,
  layout = "stack",
  plain = false,
}: {
  columns: Column<T>[];
  rows: T[];
  rowKey: (row: T) => string;
  caption: string;
  layout?: "stack" | "scroll";
  /** Inside a Card: no outer border, shadow or header fill. */
  plain?: boolean;
}) {
  const stack = layout === "stack";
  return (
    <div className={`min-w-0 overflow-hidden ${plain ? "-mx-1" : "rounded-2xl border border-border bg-surface shadow-1"}`}>
      <div
        className={`${stack ? "hidden md:block" : "block"} overflow-x-auto`}
        // Keyboard users can scroll the region; screen readers get its name.
        tabIndex={0}
        role="region"
        aria-label={`${caption} (geser untuk melihat semua kolom)`}
      >
        <table className="w-full border-collapse text-sm">
          <caption className="sr-only">{caption}</caption>
          <thead>
            <tr>
              {columns.map((c) => (
                <th
                  key={c.key}
                  scope="col"
                  className={`sticky top-0 border-b border-border px-4 py-3 text-xs font-bold tracking-wide whitespace-nowrap text-muted uppercase ${plain ? "bg-surface" : "bg-surface-variant"} ${
                    c.align === "right" ? "text-right" : "text-left"
                  }`}
                >
                  {c.header}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={rowKey(r)} className="border-t border-border transition-colors duration-(--tt-motion-fast) first:border-t-0 hover:bg-surface-variant/60">
                {columns.map((c) => (
                  <td key={c.key} className={`h-[52px] px-4 py-2 align-middle ${c.align === "right" ? "text-right whitespace-nowrap tabular-nums" : ""}`}>
                    {c.cell(r)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {stack ? (
        <ul className="divide-y divide-border md:hidden" aria-label={caption}>
          {rows.map((r) => (
            <li key={rowKey(r)} className="space-y-2 p-4">
              {columns
                .filter((c) => !c.hideOnMobile)
                .map((c) => (
                  <div key={c.key} className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
                    <span className="text-xs font-semibold text-muted">{c.header}</span>
                    <span className={`min-w-0 break-words ${c.align === "right" ? "tabular-nums" : ""}`}>{c.cell(r)}</span>
                  </div>
                ))}
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  );
}
