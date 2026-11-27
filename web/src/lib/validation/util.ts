import type { z } from "zod";
import { ApiError } from "@/lib/api/errors";

export type FieldErrors = Record<string, string>;

/** Flattens zod issues to `{ "field": "message" }` (nested paths joined by "."). First message wins. */
export function zodFieldErrors(error: z.ZodError): FieldErrors {
  const out: FieldErrors = {};
  for (const issue of error.issues) {
    const key = issue.path.length ? issue.path.map(String).join(".") : "form";
    if (!out[key]) out[key] = issue.message;
  }
  return out;
}

export function safeParseForm<S extends z.ZodType>(schema: S, values: unknown):
  | { ok: true; data: z.output<S> }
  | { ok: false; errors: FieldErrors } {
  const r = schema.safeParse(values);
  return r.success ? { ok: true, data: r.data } : { ok: false, errors: zodFieldErrors(r.error) };
}

/** Maps a backend 422 `error.details` to field errors. */
export function serverFieldErrors(err: unknown): FieldErrors | null {
  if (err instanceof ApiError && err.details && Object.keys(err.details).length > 0) return { ...err.details };
  return null;
}
