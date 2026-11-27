"use client";

import { useState, type ReactNode } from "react";
import { adminApi } from "@/lib/api/admin";
import { ApiError, errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import { Badge } from "@/components/ui/badge";
import { useToast } from "@/components/ui/toast";

/**
 * Runs a mutation with a per-key busy flag and success/error toasts.
 * Returns true when the mutation succeeded.
 */
export function useRunner(onDone?: () => void) {
  const toast = useToast();
  const [busy, setBusy] = useState<string | null>(null);
  const run = async (key: string, fn: () => Promise<unknown>, success: string): Promise<boolean> => {
    setBusy(key);
    try {
      await fn();
      toast.success(success);
      onDone?.();
      return true;
    } catch (e) {
      toast.error(errorMessage(e));
      return false;
    } finally {
      setBusy(null);
    }
  };
  return { busy, run };
}

export const LAST_ADMIN_MESSAGE = "Tidak bisa menonaktifkan admin aktif terakhir. Aktifkan atau tambahkan admin lain terlebih dahulu.";

/** Rethrows an ApiError with a clearer message for specific codes (shown inside confirm dialogs). */
export function withCodeMessages<T>(fn: () => Promise<T>, messages: Record<string, string>): Promise<T> {
  return fn().catch((e: unknown) => {
    if (e instanceof ApiError && messages[e.code]) throw new ApiError(e.status, e.code, messages[e.code], e.details);
    throw e;
  });
}

export function ActiveBadge({ active, on = "Aktif", off = "Nonaktif" }: { active: boolean; on?: string; off?: string }) {
  return active ? (
    <Badge tone="success" icon="check">
      {on}
    </Badge>
  ) : (
    <Badge tone="neutral" icon="block">
      {off}
    </Badge>
  );
}

/** Neutral "Belum dikonfigurasi" vs success "Terkonfigurasi" (never claims delivery works). */
export function ConfiguredBadge({ configured }: { configured: boolean }) {
  return configured ? (
    <Badge tone="success" icon="check">
      Terkonfigurasi
    </Badge>
  ) : (
    <Badge tone="neutral" icon="info">
      Belum dikonfigurasi
    </Badge>
  );
}

export function DependencyBadge({ value }: { value: string | null | undefined }) {
  if (value === "up")
    return (
      <Badge tone="success" icon="check">
        Berjalan
      </Badge>
    );
  if (value === "down")
    return (
      <Badge tone="error" icon="error">
        Tidak tersedia
      </Badge>
    );
  return <Badge tone="neutral">{value || "–"}</Badge>;
}

/** Collapsible JSON view for untyped server payloads (rendered as text, never HTML). */
export function JsonDetails({ value, summary = "Detail" }: { value: unknown; summary?: string }) {
  if (value === null || value === undefined || (typeof value === "object" && Object.keys(value as object).length === 0)) return <span className="text-muted">–</span>;
  return (
    <details>
      <summary className="cursor-pointer text-sm font-semibold text-primary">{summary}</summary>
      <pre className="mt-1 max-w-[60ch] overflow-x-auto rounded-md bg-surface-variant p-2 text-xs whitespace-pre-wrap">{JSON.stringify(value, null, 2)}</pre>
    </details>
  );
}

export function FormError({ message }: { message?: string }) {
  if (!message) return null;
  return (
    <p role="alert" className="rounded-md bg-error-container px-3 py-2 text-sm text-on-error-container">
      {message}
    </p>
  );
}

export function Section({ title, badge, description, children, actions }: { title: string; badge?: ReactNode; description?: ReactNode; children: ReactNode; actions?: ReactNode }) {
  return (
    <section className="rounded-lg bg-surface p-4 shadow-1">
      <div className="mb-3 flex flex-wrap items-start justify-between gap-2">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-base font-semibold">{title}</h2>
            {badge}
          </div>
          {description ? <p className="mt-1 text-sm text-muted">{description}</p> : null}
        </div>
        {actions}
      </div>
      {children}
    </section>
  );
}

/** Turns "" into null for optional text fields sent to the API. */
export function emptyToNull(v: string | null | undefined): string | null {
  const s = (v ?? "").trim();
  return s ? s : null;
}

/** Maximum page size the backend accepts (httpx.ParsePage caps page_size at 100). */
const TEACHER_OPTIONS_LIMIT = 100;

/**
 * Teacher options for a SearchableSelect filter (GET /admin/teachers, first 100 by last update).
 * `hint` explains when the list is truncated or could not be loaded.
 */
export function useTeacherOptions() {
  const state = useApi((s) => adminApi.teachers({ page: 1, page_size: TEACHER_OPTIONS_LIMIT }, s), []);
  const options = (state.data?.data ?? []).map((t) => ({ value: t.user_id, label: t.name, description: t.email ?? undefined }));
  const total = state.data?.meta.total ?? 0;
  const hint = state.error
    ? "Daftar guru gagal dimuat. Muat ulang halaman untuk mencoba lagi."
    : total > TEACHER_OPTIONS_LIMIT
      ? `Menampilkan ${TEACHER_OPTIONS_LIMIT} dari ${total} guru.`
      : undefined;
  return { options, loading: state.data === undefined && !state.error, hint };
}
