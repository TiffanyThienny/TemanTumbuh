"use client";

import { useId, useRef, useState } from "react";
import { uploadWithProgress } from "@/lib/api/client";
import { errorMessage } from "@/lib/api/errors";
import { FILE_RULES, validateFile, type FileRuleKey } from "@/lib/validation/material";
import { Button } from "./button";
import { Icon } from "./icon";

/**
 * Single-file multipart upload with progress. Client checks are a convenience;
 * the backend validates the sniffed MIME type and size.
 */
export function FileUpload<T = unknown>({
  label,
  path,
  rule,
  fieldName = "file",
  extraFields,
  onUploaded,
  disabledReason,
  buttonLabel = "Pilih File",
}: {
  label: string;
  path: string;
  rule: FileRuleKey;
  fieldName?: string;
  extraFields?: Record<string, string>;
  onUploaded?: (result: T) => void;
  disabledReason?: string;
  buttonLabel?: string;
}) {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [progress, setProgress] = useState<number | null>(null);
  const [error, setError] = useState<string>();
  const [done, setDone] = useState<string>();
  const abortRef = useRef<(() => void) | null>(null);

  const onPick = async (file: File | undefined) => {
    if (!file) return;
    setError(undefined);
    setDone(undefined);
    const invalid = validateFile(file, rule);
    if (invalid) {
      setError(invalid);
      return;
    }
    const form = new FormData();
    for (const [k, v] of Object.entries(extraFields ?? {})) form.set(k, v);
    form.set(fieldName, file);
    setProgress(0);
    const { promise, abort } = uploadWithProgress<T>(path, form, setProgress);
    abortRef.current = abort;
    try {
      const res = await promise;
      setDone(`${file.name} berhasil diunggah.`);
      onUploaded?.(res);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setProgress(null);
      abortRef.current = null;
      if (input.current) input.current.value = "";
    }
  };

  return (
    <div className="flex flex-col gap-2">
      <span id={`${id}-label`} className="text-sm font-semibold">
        {label}
      </span>
      <p id={`${id}-hint`} className="text-xs text-muted">
        {FILE_RULES[rule].hint}
      </p>
      <input
        ref={input}
        type="file"
        className="sr-only"
        accept={FILE_RULES[rule].accept}
        aria-labelledby={`${id}-label`}
        aria-describedby={`${id}-hint`}
        tabIndex={-1}
        onChange={(e) => onPick(e.target.files?.[0])}
      />
      <div className="flex flex-wrap items-center gap-2">
        <Button
          variant="secondary"
          icon="upload"
          size="sm"
          disabledReason={disabledReason}
          disabled={progress !== null}
          onClick={() => input.current?.click()}
          aria-describedby={`${id}-hint`}
        >
          {buttonLabel}
        </Button>
        {progress !== null ? (
          <>
            <div className="flex min-w-40 flex-1 items-center gap-2">
              <progress className="h-2 w-full accent-primary" max={100} value={progress} aria-label={`Mengunggah ${label}`} />
              <span className="text-xs tabular-nums">{progress}%</span>
            </div>
            <Button size="sm" variant="ghost" onClick={() => abortRef.current?.()}>
              Batalkan
            </Button>
          </>
        ) : null}
      </div>
      <div aria-live="polite">
        {error ? (
          <p className="flex items-center gap-1 text-xs text-error">
            <Icon name="error" size={14} />
            {error}
          </p>
        ) : null}
        {done ? <p className="text-xs text-success">{done}</p> : null}
      </div>
    </div>
  );
}
