"use client";

import type { ReactNode } from "react";
import { errorMessage } from "@/lib/api/errors";
import { Button } from "./button";
import { Icon } from "./icon";

export function Skeleton({ className = "h-4 w-full" }: { className?: string }) {
  return <div className={`tt-skeleton ${className}`} aria-hidden="true" />;
}

export function LoadingState({ rows = 4, label = "Memuat data…" }: { rows?: number; label?: string }) {
  return (
    <div aria-busy="true" aria-live="polite" className="space-y-3 rounded-lg bg-surface p-4 shadow-1">
      <span className="sr-only">{label}</span>
      {Array.from({ length: rows }).map((_, i) => (
        <Skeleton key={i} className={i === 0 ? "h-6 w-1/3" : "h-10 w-full"} />
      ))}
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
  icon = "inbox",
}: {
  title: string;
  description?: string;
  action?: ReactNode;
  icon?: string;
}) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-lg bg-surface px-6 py-12 text-center shadow-1">
      <span className="flex h-24 w-24 items-center justify-center rounded-full bg-secondary-container text-on-secondary-container">
        <Icon name={icon} size={48} />
      </span>
      <h2 className="text-base font-semibold">{title}</h2>
      {description ? <p className="max-w-prose text-muted">{description}</p> : null}
      {action}
    </div>
  );
}

export function ErrorState({ error, onRetry, title = "Gagal memuat data" }: { error: unknown; onRetry?: () => void; title?: string }) {
  return (
    <div role="alert" className="flex flex-col items-center gap-3 rounded-lg bg-surface px-6 py-12 text-center shadow-1">
      <span className="text-error">
        <Icon name="error" size={48} />
      </span>
      <h2 className="text-base font-semibold">{title}</h2>
      <p className="max-w-prose text-muted">{errorMessage(error)}</p>
      {onRetry ? (
        <Button icon="refresh" onClick={onRetry}>
          Coba Lagi
        </Button>
      ) : null}
    </div>
  );
}

export function Banner({
  tone = "info",
  children,
  action,
}: {
  tone?: "info" | "warning" | "error" | "success";
  children: ReactNode;
  action?: ReactNode;
}) {
  const cls = {
    info: "bg-info-container text-on-info-container",
    warning: "bg-warning-container text-on-warning-container",
    error: "bg-error-container text-on-error-container",
    success: "bg-success-container text-on-success-container",
  }[tone];
  const icon = { info: "info", warning: "error", error: "error", success: "check" }[tone];
  return (
    <div role={tone === "error" ? "alert" : "status"} className={`flex flex-wrap items-start gap-3 rounded-md border border-border px-4 py-3 ${cls}`}>
      <Icon name={icon} size={20} className="mt-px shrink-0" />
      <div className="min-w-0 flex-1">{children}</div>
      {action}
    </div>
  );
}

/**
 * Standard async region: loading skeleton, error with retry (keeps stale data
 * visible with an error banner), empty state, or content.
 */
export function AsyncView<T>({
  state,
  isEmpty,
  empty,
  children,
  rows,
}: {
  state: { data: T | undefined; error: unknown; loading: boolean; reload: () => void };
  isEmpty?: (data: T) => boolean;
  empty?: ReactNode;
  children: (data: T) => ReactNode;
  rows?: number;
}) {
  if (state.data === undefined) {
    if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
    return <LoadingState rows={rows} />;
  }
  return (
    <div aria-busy={state.loading || undefined} className="space-y-3">
      {state.error ? (
        <Banner
          tone="error"
          action={
            <Button size="sm" variant="secondary" onClick={state.reload}>
              Coba Lagi
            </Button>
          }
        >
          Gagal memperbarui data. {errorMessage(state.error)}
        </Banner>
      ) : null}
      {isEmpty && isEmpty(state.data) ? empty : children(state.data)}
    </div>
  );
}
