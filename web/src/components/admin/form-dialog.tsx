"use client";

import { useRef, useState, type FormEvent, type ReactNode } from "react";
import { ApiError, errorMessage } from "@/lib/api/errors";
import { Dialog } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { focusFirstInvalid } from "@/components/ui/field";
import { FormError } from "./common";

/**
 * Dialog wrapping a form. `onSubmit` returns field errors (blocks submit) or performs the
 * mutation; API errors are shown inside the dialog, and server field details are mapped back.
 */
export function FormDialog({
  open,
  onClose,
  title,
  description,
  submitLabel = "Simpan",
  onSubmit,
  onFieldErrors,
  children,
  wide = true,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: ReactNode;
  submitLabel?: string;
  /** Resolve to true when the dialog should close. */
  onSubmit: () => Promise<boolean>;
  onFieldErrors?: (errors: Record<string, string>) => void;
  children: ReactNode;
  wide?: boolean;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const formRef = useRef<HTMLFormElement>(null);
  const formId = `form-${title.replace(/\W+/g, "-")}`;

  const close = () => {
    if (busy) return;
    setError(undefined);
    onClose();
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(undefined);
    try {
      const done = await onSubmit();
      setBusy(false);
      if (done) onClose();
      // Validation failed: move focus to the first invalid field (it may be scrolled out of
      // view in a long dialog); without one, focus stays on the submit button.
      else focusFirstInvalid(formRef.current);
    } catch (err) {
      setBusy(false);
      if (err instanceof ApiError && Object.keys(err.details).length) {
        onFieldErrors?.(err.details);
        focusFirstInvalid(formRef.current);
      }
      setError(errorMessage(err));
    }
  };

  return (
    <Dialog
      open={open}
      onClose={close}
      title={title}
      description={description}
      wide={wide}
      footer={
        <>
          <Button variant="secondary" onClick={close}>
            Batal
          </Button>
          <Button type="submit" form={formId} loading={busy}>
            {submitLabel}
          </Button>
        </>
      }
    >
      <form ref={formRef} id={formId} noValidate onSubmit={submit} className="space-y-4">
        {children}
        <FormError message={error} />
      </form>
    </Dialog>
  );
}

/** Parses an optional integer input; returns undefined when invalid. */
export function parseIntField(v: string): number | null | undefined {
  const s = v.trim();
  if (!s) return null;
  if (!/^-?\d+$/.test(s)) return undefined;
  return Number(s);
}
