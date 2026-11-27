"use client";

import type { ReactNode } from "react";
import { Button } from "./button";
import { Icon } from "./icon";

export interface ActiveFilter {
  /** Stable key, e.g. "status". */
  key: string;
  /** Visible text, e.g. "Status: Menunggu Review". */
  label: string;
  /** Clears only this filter. */
  onClear: () => void;
}

/**
 * Toolbar above a list (design-system §4 Tables: search, filters, primary action on the right).
 * When any filter is active it lists them as removable chips plus one "Reset filter" action,
 * so the user always sees why the list is narrowed and can undo it in one step.
 */
export function FilterToolbar({
  children,
  active = [],
  onReset,
  actions,
  label = "Filter daftar",
}: {
  /** Search field and filter controls. */
  children: ReactNode;
  active?: ActiveFilter[];
  /** Clears every filter (and the search). Shown only while a filter is active. */
  onReset?: () => void;
  /** Right-aligned actions (e.g. export). */
  actions?: ReactNode;
  label?: string;
}) {
  return (
    <div className="mb-4 space-y-3" role="group" aria-label={label}>
      <div className="flex flex-wrap items-end gap-3">
        {children}
        {actions ? <div className="flex flex-wrap items-end gap-2 sm:ml-auto">{actions}</div> : null}
      </div>
      {active.length ? (
        <div className="flex flex-wrap items-center gap-2" aria-live="polite">
          <span className="text-xs font-semibold text-muted">Filter aktif:</span>
          <ul className="flex flex-wrap gap-2" aria-label="Filter aktif">
            {active.map((f) => (
              <li key={f.key} className="inline-flex h-chip max-w-full items-center gap-1 rounded-full border border-primary bg-primary-container pr-1 pl-3 text-xs font-semibold text-on-primary-container">
                <span className="truncate">{f.label}</span>
                <button
                  type="button"
                  aria-label={`Hapus filter ${f.label}`}
                  title="Hapus filter"
                  className="tt-hit flex size-6 shrink-0 items-center justify-center rounded-full transition-colors duration-(--tt-motion-fast) hover:bg-secondary-container"
                  onClick={f.onClear}
                >
                  <Icon name="close" size={16} />
                </button>
              </li>
            ))}
          </ul>
          {onReset ? (
            <Button size="sm" variant="ghost" icon="refresh" onClick={onReset}>
              Reset filter
            </Button>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}

/** Label for a select value: "Status: Disetujui". */
export function optionLabel(prefix: string, options: { value: string; label: string }[], value: string): string {
  return `${prefix}: ${options.find((o) => o.value === value)?.label ?? value}`;
}
