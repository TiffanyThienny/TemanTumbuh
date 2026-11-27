"use client";

import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import { Icon } from "./icon";

type ToastTone = "neutral" | "success" | "error" | "warning" | "info";
interface ToastItem {
  id: number;
  tone: ToastTone;
  message: string;
  persistent: boolean;
}

interface ToastApi {
  show: (message: string, tone?: ToastTone, opts?: { persistent?: boolean }) => void;
  success: (message: string) => void;
  error: (message: string) => void;
}

const ToastContext = createContext<ToastApi | null>(null);

const TONE: Record<ToastTone, string> = {
  neutral: "bg-inverse-surface text-inverse-on-surface",
  success: "bg-success-container text-on-success-container",
  error: "bg-error-container text-on-error-container",
  warning: "bg-warning-container text-on-warning-container",
  info: "bg-info-container text-on-info-container",
};
const ICON: Record<ToastTone, string> = { neutral: "info", success: "check", error: "error", warning: "error", info: "info" };

function ToastView({ item, dismiss }: { item: ToastItem; dismiss: (id: number) => void }) {
  const [paused, setPaused] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => {
    if (item.persistent || paused) return;
    timer.current = setTimeout(() => dismiss(item.id), 4000);
    return () => {
      if (timer.current) clearTimeout(timer.current);
    };
  }, [item.persistent, item.id, paused, dismiss]);
  return (
    <li
      className={`tt-anim-pop pointer-events-auto flex w-full items-start gap-3 rounded-md px-4 py-3 shadow-3 ${TONE[item.tone]}`}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={() => setPaused(false)}
    >
      <Icon name={ICON[item.tone]} size={20} className="mt-px shrink-0" />
      <p className="flex-1 text-sm">{item.message}</p>
      <button
        type="button"
        onClick={() => dismiss(item.id)}
        aria-label="Tutup pesan"
        className="tt-hit -my-1 -mr-2 flex size-8 shrink-0 items-center justify-center rounded-sm opacity-80 hover:opacity-100"
      >
        <Icon name="close" size={20} />
      </button>
    </li>
  );
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([]);
  const nextId = useRef(1);
  const dismiss = useCallback((id: number) => setItems((xs) => xs.filter((x) => x.id !== id)), []);
  const show = useCallback<ToastApi["show"]>((message, tone = "neutral", opts) => {
    const id = nextId.current++;
    // Errors stay until dismissed (WCAG 2.2.1: a failed action is often reported only here);
    // other tones close after the timeout. At most 4 toasts are kept, so errors cannot pile up.
    setItems((xs) => [...xs.slice(-3), { id, tone, message, persistent: opts?.persistent ?? tone === "error" }]);
  }, []);
  const [api] = useState<ToastApi>(() => ({
    show,
    success: (m) => show(m, "success"),
    error: (m) => show(m, "error"),
  }));

  const polite = items.filter((i) => i.tone !== "error");
  const assertive = items.filter((i) => i.tone === "error");
  return (
    <ToastContext.Provider value={api}>
      {children}
      <div className="pointer-events-none fixed right-4 bottom-4 z-[60] flex w-[min(420px,calc(100vw-2rem))] flex-col gap-2">
        {/* The live role sits on a wrapper: on the <ul> itself it would replace the list role and
            leave the <li> toasts without a list parent. */}
        <div role="status" aria-live="polite">
          <ul className="flex flex-col gap-2">
            {polite.map((i) => (
              <ToastView key={i.id} item={i} dismiss={dismiss} />
            ))}
          </ul>
        </div>
        <div role="alert" aria-live="assertive">
          <ul className="flex flex-col gap-2">
            {assertive.map((i) => (
              <ToastView key={i.id} item={i} dismiss={dismiss} />
            ))}
          </ul>
        </div>
      </div>
    </ToastContext.Provider>
  );
}

export function useToast(): ToastApi {
  const ctx = useContext(ToastContext);
  if (!ctx) throw new Error("useToast must be used inside <ToastProvider>");
  return ctx;
}
