"use client";

import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { errorMessage } from "@/lib/api/errors";
import { Button } from "./button";
import { TextArea } from "./field";
import { Icon } from "./icon";

const FOCUSABLE = 'a[href],button:not([disabled]),textarea:not([disabled]),input:not([disabled]),select:not([disabled]),[tabindex]:not([tabindex="-1"])';
const FLOATING = '[role="dialog"],[role="menu"],[role="listbox"]';
/** Open dialogs, innermost last: only the top one handles keys and focus. */
const openDialogs: HTMLElement[] = [];

/**
 * Modal dialog (design-system §4): focus moves into the dialog, Tab is trapped, Esc closes,
 * focus returns to the trigger, the page behind does not scroll. Scrim 40%, radius 24, elevation 3.
 */
export function Dialog({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  initialFocusRef,
  wide,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: ReactNode;
  children?: ReactNode;
  footer?: ReactNode;
  initialFocusRef?: React.RefObject<HTMLElement | null>;
  wide?: boolean;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const titleId = useId();
  const descId = useId();

  // Callers often pass an inline onClose; keep the latest one in a ref so the effect below runs
  // only when `open` changes. (Re-running it on every render moved focus back to the first field
  // while the user typed in another one.)
  const onCloseRef = useRef(onClose);
  useLayoutEffect(() => {
    onCloseRef.current = onClose;
  });

  useEffect(() => {
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    const node = ref.current;
    if (!node) return;
    openDialogs.push(node);
    const isTop = () => openDialogs[openDialogs.length - 1] === node;
    const focusables = () => Array.from(node.querySelectorAll<HTMLElement>(FOCUSABLE));
    const body = node.querySelector<HTMLElement>("[data-dialog-body]");
    const footerNode = node.querySelector<HTMLElement>("[data-dialog-footer]");
    const target =
      initialFocusRef?.current ?? body?.querySelector<HTMLElement>(FOCUSABLE) ?? footerNode?.querySelector<HTMLElement>(FOCUSABLE) ?? node;
    target.focus();
    const onKey = (e: KeyboardEvent) => {
      // Only the top-most dialog reacts, so a confirm opened over a form dialog closes alone.
      if (!isTop()) return;
      if (e.key === "Escape") {
        e.stopPropagation();
        onCloseRef.current();
      } else if (e.key === "Tab") {
        const items = focusables();
        if (!items.length) {
          e.preventDefault();
          node.focus();
          return;
        }
        const first = items[0];
        const last = items[items.length - 1];
        const active = document.activeElement;
        // Focus that already left the dialog (e.g. onto <body> after a focused element unmounted)
        // is pulled back in instead of continuing into the page behind the modal.
        const outside = !node.contains(active);
        if (e.shiftKey && (active === first || active === node || outside)) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && (active === last || outside)) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    // The element inside this dialog that last had focus, so focus that escapes (e.g. a click on
    // a toast close) comes back to where the user was instead of jumping to the close button.
    let lastFocused: HTMLElement = target;
    const restore = () => {
      const back = lastFocused.isConnected && node.contains(lastFocused) && (lastFocused === node || lastFocused.matches(FOCUSABLE)) ? lastFocused : (focusables()[0] ?? node);
      back.focus();
    };
    // A floating layer keeps its focus only when it is its own portal layer (listbox, menu, popover)
    // or a dialog that is not part of this modal stack. A lower dialog in the stack, or anything
    // inside one, is behind this modal and must not take focus.
    const isForeignLayer = (el: Element) => {
      const layer = el.closest<HTMLElement>(FLOATING);
      if (!layer) return false;
      return !openDialogs.some((d) => d !== node && (d === layer || d.contains(layer)));
    };
    const onFocusIn = (e: FocusEvent) => {
      if (!isTop()) return;
      const el = e.target;
      if (!(el instanceof Element)) return;
      if (node.contains(el)) {
        if (el instanceof HTMLElement) lastFocused = el;
        return;
      }
      if (isForeignLayer(el)) return;
      restore();
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("focusin", onFocusIn);
    const overflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("focusin", onFocusIn);
      const i = openDialogs.lastIndexOf(node);
      if (i >= 0) openDialogs.splice(i, 1);
      document.body.style.overflow = overflow;
      previous?.focus?.();
    };
  }, [open, initialFocusRef]);

  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center p-4 sm:items-center">
      <div className="tt-anim-fade absolute inset-0 bg-scrim" aria-hidden="true" onClick={onClose} />
      <div
        ref={ref}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={description ? descId : undefined}
        tabIndex={-1}
        className={`tt-anim-dialog relative flex max-h-[min(90dvh,100%)] w-full flex-col overflow-hidden rounded-xl bg-surface shadow-3 outline-none ${wide ? "max-w-2xl" : "max-w-[400px]"}`}
      >
        <div className="flex items-start justify-between gap-3 px-6 pt-6">
          <h2 id={titleId} className="text-[22px] leading-7 font-semibold">
            {title}
          </h2>
          <button
            type="button"
            aria-label="Tutup dialog"
            title="Tutup"
            className="-mt-1 -mr-2 flex size-icon-button shrink-0 items-center justify-center rounded-md text-on-surface-variant transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant hover:text-on-surface"
            onClick={onClose}
          >
            <Icon name="close" size={20} />
          </button>
        </div>
        <div data-dialog-body className="min-h-0 flex-1 overflow-y-auto px-6 pb-6">
        {description ? (
          <div id={descId} className="mt-2 text-on-surface-variant">
            {description}
          </div>
        ) : null}
        {children ? <div className="mt-4">{children}</div> : null}
        </div>
        {footer ? (
          <div data-dialog-footer className="flex flex-col-reverse gap-2 border-t border-border px-6 py-4 sm:flex-row sm:flex-wrap sm:justify-end [&>*]:w-full sm:[&>*]:w-auto">{footer}</div>
        ) : null}
      </div>
    </div>
  );
}

export interface ConfirmOptions {
  title: string;
  description: ReactNode;
  confirmLabel: string;
  destructive?: boolean;
  /** Require a reason textarea; the value is passed to onConfirm. */
  reason?: { label: string; required?: boolean; minLength?: number };
  onConfirm: (reason: string) => Promise<unknown> | unknown;
}

/** Confirmation dialog with optional required reason. Default focus on "Batal" for destructive actions. */
export function ConfirmDialog({ options, onClose }: { options: ConfirmOptions | null; onClose: () => void }) {
  const cancelRef = useRef<HTMLButtonElement>(null);
  const [reason, setReason] = useState("");
  const [fieldError, setFieldError] = useState<string>();
  const [submitError, setSubmitError] = useState<string>();
  const [busy, setBusy] = useState(false);

  const close = () => {
    if (busy) return;
    setReason("");
    setFieldError(undefined);
    setSubmitError(undefined);
    onClose();
  };

  const submit = async () => {
    if (!options) return;
    const min = options.reason?.minLength ?? 3;
    if (options.reason && (options.reason.required ?? true) && reason.trim().length < min) {
      setFieldError(`Alasan wajib diisi, minimal ${min} karakter.`);
      return;
    }
    setBusy(true);
    setSubmitError(undefined);
    try {
      await options.onConfirm(reason.trim());
      setBusy(false);
      setReason("");
      onClose();
    } catch (e) {
      setBusy(false);
      setSubmitError(errorMessage(e));
    }
  };

  return (
    <Dialog
      open={Boolean(options)}
      onClose={close}
      title={options?.title ?? ""}
      description={options?.description}
      initialFocusRef={options?.destructive && !options.reason ? cancelRef : undefined}
      footer={
        <>
          <Button ref={cancelRef} variant="secondary" onClick={close}>
            Batal
          </Button>
          <Button variant={options?.destructive ? "destructive" : "primary"} loading={busy} onClick={submit}>
            {options?.confirmLabel}
          </Button>
        </>
      }
    >
      {options?.reason ? (
        <TextArea
          label={options.reason.label}
          required={options.reason.required ?? true}
          value={reason}
          error={fieldError}
          maxLength={1000}
          onChange={(e) => {
            setReason(e.target.value);
            setFieldError(undefined);
          }}
        />
      ) : null}
      {submitError ? (
        <p role="alert" className="mt-3 rounded-md bg-error-container px-3 py-2 text-sm text-on-error-container">
          {submitError}
        </p>
      ) : null}
    </Dialog>
  );
}

/** Hook helper: `const confirm = useConfirm(); confirm.open({...}); <confirm.Element />` */
export function useConfirm() {
  const [options, setOptions] = useState<ConfirmOptions | null>(null);
  return {
    open: setOptions,
    element: <ConfirmDialog options={options} onClose={() => setOptions(null)} />,
  };
}
