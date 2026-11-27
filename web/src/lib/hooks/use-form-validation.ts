"use client";

import { useCallback, useMemo, useState } from "react";
import type { z } from "zod";
import { safeParseForm, type FieldErrors } from "@/lib/validation/util";

/**
 * Validation timing for forms (TT-020, design-system §4 Inputs):
 * - no errors before the user interacts with a field;
 * - a field is validated on blur once it has been edited (tabbing through an empty field does not
 *   flag it), and re-validated on every change after that;
 * - submit validates everything and shows every error;
 * - server errors are shown on their field (or as a form-level message) until that field changes.
 * The rules themselves stay in the zod schema (presentation only).
 */
export function useFormValidation<S extends z.ZodType, V extends Record<string, unknown>>(schema: S, initial: V) {
  const [values, setValues] = useState<V>(initial);
  const [dirty, setDirty] = useState<Record<string, boolean>>({});
  const [touched, setTouched] = useState<Record<string, boolean>>({});
  const [submitted, setSubmitted] = useState(false);
  const [serverErrors, setServerErrorsState] = useState<FieldErrors>({});

  const clientErrors = useMemo(() => {
    const r = safeParseForm(schema, values);
    return r.ok ? {} : r.errors;
  }, [schema, values]);

  const errors = useMemo(() => {
    const out: FieldErrors = {};
    for (const [k, v] of Object.entries(clientErrors)) if (submitted || touched[k]) out[k] = v;
    for (const [k, v] of Object.entries(serverErrors)) if (!out[k]) out[k] = v;
    return out;
  }, [clientErrors, serverErrors, submitted, touched]);

  const setValue = useCallback(<K extends keyof V & string>(name: K, value: V[K]) => {
    setValues((s) => ({ ...s, [name]: value }));
    setDirty((d) => (d[name] ? d : { ...d, [name]: true }));
    setServerErrorsState((e) => {
      if (!(name in e)) return e;
      const next = { ...e };
      delete next[name];
      return next;
    });
  }, []);

  /** Call on blur. Marks the field as touched only when it was edited (or after a submit). */
  const blur = useCallback(
    (name: keyof V & string) => {
      if (dirty[name]) setTouched((t) => (t[name] ? t : { ...t, [name]: true }));
    },
    [dirty],
  );

  /** Marks a field touched immediately (checkboxes, tags: a change is a completed interaction). */
  const touch = useCallback((name: keyof V & string) => setTouched((t) => (t[name] ? t : { ...t, [name]: true })), []);

  /** Validates everything. Returns the parsed data or null (errors are then visible). */
  const submit = useCallback((): z.output<S> | null => {
    setSubmitted(true);
    const r = safeParseForm(schema, values);
    return r.ok ? r.data : null;
  }, [schema, values]);

  /** Shows server field errors (e.g. 422 details, EMAIL_TAKEN) until the field is edited again. */
  const setServerErrors = useCallback((e: FieldErrors) => setServerErrorsState(e), []);

  return { values, setValue, blur, touch, submit, errors, submitted, setServerErrors };
}
