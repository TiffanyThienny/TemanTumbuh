"use client";

import { useEffect } from "react";
import type { ListMeta } from "@/lib/api/types";
import { Icon } from "./icon";

export function pageRange(current: number, totalPages: number): (number | "…")[] {
  if (totalPages <= 7) return Array.from({ length: totalPages }, (_, i) => i + 1);
  const out: (number | "…")[] = [1];
  const start = Math.max(2, current - 1);
  const end = Math.min(totalPages - 1, current + 1);
  if (start > 2) out.push("…");
  for (let i = start; i <= end; i++) out.push(i);
  if (end < totalPages - 1) out.push("…");
  out.push(totalPages);
  return out;
}

/**
 * Every list in `docs/api/api.md` returns `meta` (refunds and payouts included since TT-022).
 * This is a fallback for an older backend that still returns a plain array without `meta`:
 * `apiList` then fills in `{page:1, page_size:n, total:n}`. Such a list is always complete, so
 * a pager or page-size control would do nothing. Returns false for that shape. (A real `meta`
 * that happens to match it describes a single full page, where a pager has nothing to do either.)
 */
export function isPaged(meta: ListMeta, count: number): boolean {
  return !(meta.page === 1 && meta.total === count && meta.page_size === count);
}

/**
 * The last existing page when the current page is past the end, otherwise null.
 * This happens after a refresh that removed rows (e.g. the last item on the last page was
 * approved and left the filter): the server returns an empty `data` for `page > 1` while
 * `meta.total > 0`. Showing an empty state then would be false.
 */
export function outOfRangePage(meta: ListMeta, count: number): number | null {
  if (count > 0 || meta.page <= 1 || meta.total <= 0) return null;
  const last = Math.max(1, Math.ceil(meta.total / Math.max(1, meta.page_size)));
  // Only move backwards, so an inconsistent response can never cause a fetch loop.
  return last < meta.page ? last : null;
}

/**
 * Moves to the last page when the loaded page is past the end (see `outOfRangePage`).
 * Returns true while that recovery is pending, so the caller can show a loading state
 * instead of an empty state. Returns false when the last fetch failed (`error`), so the
 * error banner is not paired with a skeleton that never resolves.
 */
export function usePageRecovery(
  list: { data: readonly unknown[]; meta: ListMeta } | null | undefined,
  setPage: (page: number) => void,
  error?: unknown,
): boolean {
  const target = list ? outOfRangePage(list.meta, list.data.length) : null;
  useEffect(() => {
    if (target !== null) setPage(target);
  }, [target, setPage]);
  return target !== null && !error;
}

/**
 * List footer that is honest about pagination: the full pager when the server paginated,
 * otherwise a plain count of the complete list.
 */
export function ListPager({
  meta,
  count,
  onPage,
  onPageSize,
}: {
  meta: ListMeta;
  count: number;
  onPage: (page: number) => void;
  onPageSize?: (size: number) => void;
}) {
  if (isPaged(meta, count)) return <Pagination meta={meta} onPage={onPage} onPageSize={onPageSize} />;
  return <p className="py-2 text-xs text-muted">Menampilkan semua {count}</p>;
}

export function Pagination({
  meta,
  onPage,
  onPageSize,
}: {
  meta: ListMeta;
  onPage: (page: number) => void;
  onPageSize?: (size: number) => void;
}) {
  const totalPages = Math.max(1, Math.ceil(meta.total / Math.max(1, meta.page_size)));
  const from = meta.total === 0 ? 0 : (meta.page - 1) * meta.page_size + 1;
  const to = Math.min(meta.total, meta.page * meta.page_size);
  const btn =
    "inline-flex h-control-sm min-w-control-sm items-center justify-center rounded-md px-2 text-sm font-semibold transition-colors duration-(--tt-motion-fast) disabled:cursor-not-allowed disabled:text-disabled-text disabled:hover:bg-transparent";
  return (
    <nav aria-label="Navigasi halaman" className="flex flex-wrap items-center justify-between gap-3 py-2">
      <p className="text-xs text-muted">
        Menampilkan {from}–{to} dari {meta.total}
      </p>
      <div className="flex flex-wrap items-center gap-2">
        {onPageSize ? (
          <label className="flex items-center gap-2 text-xs text-muted">
            Per halaman
            <select
              className="h-control-sm cursor-pointer rounded-md border border-border-strong bg-surface px-2 text-sm text-on-surface hover:border-on-surface-variant"
              value={meta.page_size}
              onChange={(e) => onPageSize(Number(e.target.value))}
            >
              {[10, 20, 50].map((n) => (
                <option key={n} value={n}>
                  {n}
                </option>
              ))}
            </select>
          </label>
        ) : null}
        <button
          type="button"
          className={`${btn} text-primary hover:bg-surface-variant`}
          disabled={meta.page <= 1}
          onClick={() => onPage(meta.page - 1)}
          aria-label="Halaman sebelumnya"
        >
          <Icon name="chevronLeft" size={18} />
        </button>
        {pageRange(meta.page, totalPages).map((p, i) =>
          p === "…" ? (
            <span key={`e${i}`} className="px-1 text-muted" aria-hidden="true">
              …
            </span>
          ) : (
            <button
              key={p}
              type="button"
              className={`${btn} ${p === meta.page ? "bg-primary text-on-primary" : "text-primary hover:bg-surface-variant active:bg-neutral-container active:text-primary-hover"}`}
              aria-current={p === meta.page ? "page" : undefined}
              aria-label={`Halaman ${p}`}
              onClick={() => onPage(p)}
            >
              {p}
            </button>
          ),
        )}
        <button
          type="button"
          className={`${btn} text-primary hover:bg-surface-variant`}
          disabled={meta.page >= totalPages}
          onClick={() => onPage(meta.page + 1)}
          aria-label="Halaman berikutnya"
        >
          <Icon name="chevronRight" size={18} />
        </button>
      </div>
    </nav>
  );
}
