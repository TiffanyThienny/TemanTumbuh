"use client";

import { useEffect, useId, useLayoutEffect, useRef, type ReactNode } from "react";
import { Icon } from "./icon";

const FOCUSABLE = 'a[href],button:not([disabled]),textarea:not([disabled]),input:not([disabled]),select:not([disabled]),[tabindex]:not([tabindex="-1"])';

/**
 * Modal side drawer (navigation below the `lg` breakpoint, design-system §3/§6).
 * - focus moves to the close button when it opens, Tab/Shift+Tab stay inside;
 * - Esc and a click on the scrim close it; focus returns to the element that opened it;
 * - the page behind does not scroll; slide-in uses `tt-anim-drawer` (instant with reduced motion).
 */
export function Drawer({
  open,
  onClose,
  label,
  header,
  children,
  id,
}: {
  open: boolean;
  onClose: () => void;
  /** Accessible name of the drawer, e.g. "Menu navigasi". */
  label: string;
  /** Content left of the close button (brand). */
  header?: ReactNode;
  children: ReactNode;
  id?: string;
}) {
  const panel = useRef<HTMLDivElement>(null);
  const autoId = useId();
  const onCloseRef = useRef(onClose);
  useLayoutEffect(() => {
    onCloseRef.current = onClose;
  });

  useEffect(() => {
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    const node = panel.current;
    node?.querySelector<HTMLElement>("[data-drawer-close]")?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.stopPropagation();
        onCloseRef.current();
      } else if (e.key === "Tab" && node) {
        const items = Array.from(node.querySelectorAll<HTMLElement>(FOCUSABLE));
        if (!items.length) return;
        const first = items[0];
        const last = items[items.length - 1];
        const active = document.activeElement;
        if (e.shiftKey && (active === first || !node.contains(active))) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && (active === last || !node.contains(active))) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener("keydown", onKey);
    const overflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", onKey);
      document.body.style.overflow = overflow;
      previous?.focus?.();
    };
  }, [open]);

  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50" id={id ?? autoId}>
      <div className="tt-anim-fade absolute inset-0 bg-scrim" aria-hidden="true" onClick={onClose} />
      <div
        ref={panel}
        role="dialog"
        aria-modal="true"
        aria-label={label}
        className="tt-anim-drawer relative flex h-full w-[min(18rem,calc(100vw-3rem))] flex-col bg-surface shadow-3"
      >
        <div className="flex h-header shrink-0 items-center justify-between gap-2 border-b border-border px-3">
          <div className="min-w-0">{header}</div>
          <button
            type="button"
            data-drawer-close
            aria-label="Tutup menu"
            title="Tutup menu"
            className="flex size-11 shrink-0 items-center justify-center rounded-md text-on-surface transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant active:bg-neutral-container"
            onClick={onClose}
          >
            <Icon name="close" size={24} />
          </button>
        </div>
        <div className="min-h-0 flex-1 overflow-y-auto p-3">{children}</div>
      </div>
    </div>
  );
}
