"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { notificationsApi, safeDeepLink, unreadBadgeText } from "@/lib/api/notifications";
import { errorMessage } from "@/lib/api/errors";
import type { Notification } from "@/lib/api/types";
import { formatRelative } from "@/lib/format";
import { Icon } from "@/components/ui/icon";
import { Button } from "@/components/ui/button";
import { Portal, useAnchoredPosition } from "@/components/ui/popover";
import { SrOnly } from "@/components/ui/sr-only";

export const UNREAD_POLL_MS = 30_000;

export function NotificationBell({ role, pollMs = UNREAD_POLL_MS }: { role: "TEACHER" | "ADMIN"; pollMs?: number }) {
  const router = useRouter();
  const [count, setCount] = useState(0);
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<Notification[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [marking, setMarking] = useState(false);
  const wrap = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  // Portal + fixed position: never clipped by the sticky header, kept inside the viewport.
  const pos = useAnchoredPosition(trigger, open, { preferredHeight: 520, minWidth: 360, align: "end" });
  const base = role === "TEACHER" ? "/teacher" : "/admin";

  const refreshCount = useCallback(async () => {
    try {
      const r = await notificationsApi.unreadCount();
      setCount(r?.count ?? 0);
    } catch {
      // Keep last known count; the next poll retries.
    }
  }, []);

  useEffect(() => {
    let alive = true;
    const tick = () => {
      if (alive && document.visibilityState !== "hidden") void refreshCount();
    };
    const first = setTimeout(tick, 0);
    const t = setInterval(tick, pollMs);
    return () => {
      alive = false;
      clearTimeout(first);
      clearInterval(t);
    };
  }, [pollMs, refreshCount]);

  const loadList = useCallback(async () => {
    setError(null);
    try {
      const r = await notificationsApi.list({ page: 1, page_size: 5 });
      setItems(r.data);
    } catch (e) {
      setError(errorMessage(e));
    }
  }, []);

  const close = useCallback((returnFocus: boolean) => {
    setOpen(false);
    if (returnFocus) trigger.current?.focus();
  }, []);

  useEffect(() => {
    if (!open) return;
    panel.current?.focus();
    const inside = (t: EventTarget | null) => t instanceof Node && (Boolean(wrap.current?.contains(t)) || Boolean(panel.current?.contains(t)));
    const onDown = (e: MouseEvent) => {
      if (!inside(e.target)) close(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") close(true);
    };
    const onFocusIn = (e: FocusEvent) => {
      // Keyboard focus left the popover (e.g. Tab past the last item): close it.
      if (!inside(e.target)) close(false);
    };
    document.addEventListener("mousedown", onDown);
    document.addEventListener("keydown", onKey);
    document.addEventListener("focusin", onFocusIn);
    return () => {
      document.removeEventListener("mousedown", onDown);
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("focusin", onFocusIn);
    };
  }, [open, close]);

  const markAll = async () => {
    setMarking(true);
    try {
      await notificationsApi.markAllRead();
      setCount(0);
      setItems((xs) => xs?.map((n) => ({ ...n, read_at: n.read_at ?? new Date().toISOString() })) ?? xs);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setMarking(false);
    }
  };

  const openItem = async (n: Notification) => {
    if (!n.read_at) {
      try {
        await notificationsApi.markRead(n.id);
        setCount((c) => Math.max(0, c - 1));
      } catch {
        // Navigation still proceeds.
      }
    }
    setOpen(false);
    router.push(safeDeepLink(n.deep_link, role) ?? `${base}/notifications`);
  };

  const badge = unreadBadgeText(count);
  const label = count > 0 ? `Notifikasi, ${count} belum dibaca` : "Notifikasi, tidak ada yang belum dibaca";

  return (
    <div ref={wrap} className="relative">
      <button
        ref={trigger}
        type="button"
        className="relative flex size-12 items-center justify-center rounded-full text-on-surface transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant active:bg-neutral-container aria-expanded:bg-surface-variant"
        aria-label={label}
        aria-expanded={open}
        aria-haspopup="dialog"
        onClick={() => {
          const next = !open;
          setOpen(next);
          if (next) void loadList();
        }}
      >
        <Icon name="bell" size={24} />
        {badge ? (
          <span
            data-testid="unread-badge"
            aria-hidden="true"
            className="absolute top-2 right-2 flex h-4 min-w-4 items-center justify-center rounded-full bg-error px-1 text-[11px] leading-4 font-semibold text-on-error"
          >
            {badge}
          </span>
        ) : null}
      </button>
      {open ? (
        <Portal>
          <div
            ref={panel}
            role="dialog"
            aria-label="Notifikasi terbaru"
            tabIndex={-1}
            style={pos.style}
            className="tt-anim-pop z-[80] flex flex-col overflow-hidden rounded-md border border-border bg-surface shadow-3 outline-none"
          >
            <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b border-border px-3 py-2">
              <h2 className="text-sm font-semibold">Notifikasi</h2>
              <Button size="sm" variant="ghost" loading={marking} onClick={markAll} disabledReason={count === 0 ? "Tidak ada notifikasi belum dibaca." : undefined}>
                Tandai semua dibaca
              </Button>
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto p-1">
              {error ? (
                <div role="alert" className="flex flex-wrap items-center justify-between gap-2 px-2 py-3 text-sm text-error">
                  {error}
                  <Button size="sm" variant="secondary" onClick={loadList}>
                    Coba Lagi
                  </Button>
                </div>
              ) : items === null ? (
                <div className="space-y-2 px-2 py-3" aria-busy="true">
                  <span className="sr-only">Memuat notifikasi…</span>
                  <div className="tt-skeleton h-4 w-2/3" aria-hidden="true" />
                  <div className="tt-skeleton h-4 w-full" aria-hidden="true" />
                  <div className="tt-skeleton h-4 w-1/2" aria-hidden="true" />
                </div>
              ) : items.length === 0 ? (
                <p className="flex items-center gap-2 px-2 py-6 text-sm text-muted">
                  <Icon name="inbox" size={20} />
                  Belum ada notifikasi
                </p>
              ) : (
                <ul>
                  {items.map((n) => (
                    <li key={n.id}>
                      <button
                        type="button"
                        onClick={() => openItem(n)}
                        className={`flex min-h-11 w-full flex-col items-start gap-0.5 rounded-sm border-l-4 px-3 py-2 text-left transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant ${
                          n.read_at ? "border-transparent" : "border-primary"
                        }`}
                      >
                        <span className={`text-sm ${n.read_at ? "" : "font-bold"}`}>
                          {n.title}
                          {!n.read_at ? <SrOnly>(Belum dibaca)</SrOnly> : null}
                        </span>
                        <span className="line-clamp-2 text-xs text-muted">{n.body}</span>
                        <span className="text-xs text-muted">{formatRelative(n.created_at)}</span>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>
            <div className="shrink-0 border-t border-border px-3 py-2">
              <Link href={`${base}/notifications`} className="tt-link text-sm" onClick={() => setOpen(false)}>
                Lihat semua notifikasi
              </Link>
            </div>
          </div>
        </Portal>
      ) : null}
    </div>
  );
}
