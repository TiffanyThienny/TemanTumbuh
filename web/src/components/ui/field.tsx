"use client";

import { useId, useRef, useState, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from "react";
import { Icon } from "./icon";
import { SrOnly } from "./sr-only";

/**
 * Shared control frame (design-system §4 Inputs): surface fill, 1px borderStrong, radius 12,
 * 40px high (44px below md). Hover darkens the border, focus shows the 2px focus ring,
 * error uses a 2px error border, disabled uses the disabled tokens.
 */
export const CONTROL =
  "w-full rounded-md border border-border-strong bg-surface px-3 text-sm text-on-surface placeholder:text-muted " +
  "transition-[border-color,box-shadow] duration-(--tt-motion-fast) ease-standard " +
  "hover:border-on-surface-variant focus-visible:border-focus-ring " +
  "disabled:cursor-not-allowed disabled:border-disabled-container disabled:bg-disabled-container disabled:text-disabled-text " +
  "[&[readonly]]:bg-surface-variant " +
  "aria-[invalid=true]:border-2 aria-[invalid=true]:border-error";

interface FieldShellProps {
  label: string;
  required?: boolean;
  hint?: ReactNode;
  error?: string;
  /** Positive confirmation shown below the field (e.g. "Email tersedia"). Ignored while there is an error. */
  success?: string;
  children: (ids: { id: string; describedBy: string | undefined; invalid: boolean }) => ReactNode;
  className?: string;
  /** Visually hide the label (it stays the accessible name). */
  hideLabel?: boolean;
}

export function FieldShell({ label, required, hint, error, success, children, className, hideLabel }: FieldShellProps) {
  const id = useId();
  const hintId = hint ? `${id}-hint` : undefined;
  const errId = error ? `${id}-err` : undefined;
  const okId = success && !error ? `${id}-ok` : undefined;
  const describedBy = [errId, okId, hintId].filter(Boolean).join(" ") || undefined;
  return (
    <div className={`flex min-w-0 flex-col gap-1.5 ${className ?? ""}`}>
      <label htmlFor={id} className={hideLabel ? "sr-only" : "text-sm font-semibold"}>
        {label}
        {required ? (
          <>
            <span aria-hidden="true" className="text-error">
              {" "}*
            </span>
            <SrOnly>(wajib)</SrOnly>
          </>
        ) : null}
      </label>
      {children({ id, describedBy, invalid: Boolean(error) })}
      {error ? (
        <p id={errId} className="flex items-start gap-1 text-xs text-error">
          <Icon name="error" size={16} className="mt-px shrink-0" />
          <span>{error}</span>
        </p>
      ) : success ? (
        <p id={okId} className="flex items-start gap-1 text-xs text-success">
          <Icon name="check" size={16} className="mt-px shrink-0" />
          <span>{success}</span>
        </p>
      ) : null}
      {hint ? (
        <p id={hintId} className="text-xs text-muted">
          {hint}
        </p>
      ) : null}
    </div>
  );
}

type Common = { label: string; hint?: ReactNode; error?: string; success?: string; required?: boolean; className?: string; hideLabel?: boolean };

export function TextField({ label, hint, error, success, required, className, hideLabel, ...rest }: Common & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <FieldShell label={label} hint={hint} error={error} success={success} required={required} className={className} hideLabel={hideLabel}>
      {({ id, describedBy, invalid }) => (
        <input
          id={id}
          name={rest.name}
          aria-describedby={describedBy}
          aria-invalid={invalid || undefined}
          aria-required={required || undefined}
          className={`${CONTROL} h-control`}
          {...rest}
        />
      )}
    </FieldShell>
  );
}

/** Password input with a show/hide toggle. Hidden by default; the toggle is a labelled pressed-state button. */
/**
 * `aria-describedby` passed in is merged after the field's own error/hint ids (e.g. a password
 * checklist rendered outside the field).
 */
export function PasswordField({
  label,
  hint,
  error,
  success,
  required,
  className,
  hideLabel,
  "aria-describedby": extraDescribedBy,
  ...rest
}: Common & Omit<InputHTMLAttributes<HTMLInputElement>, "type">) {
  const [show, setShow] = useState(false);
  return (
    <FieldShell label={label} hint={hint} error={error} success={success} required={required} className={className} hideLabel={hideLabel}>
      {({ id, describedBy, invalid }) => (
        <div className="relative">
          <input
            id={id}
            type={show ? "text" : "password"}
            aria-describedby={[describedBy, extraDescribedBy].filter(Boolean).join(" ") || undefined}
            aria-invalid={invalid || undefined}
            aria-required={required || undefined}
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            className={`${CONTROL} h-control pr-12`}
            {...rest}
          />
          <button
            type="button"
            className="absolute inset-y-0 right-0 flex w-11 items-center justify-center rounded-md text-on-surface-variant transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant hover:text-on-surface disabled:text-disabled-text"
            aria-pressed={show}
            aria-label="Tampilkan kata sandi"
            aria-controls={id}
            title={show ? "Sembunyikan kata sandi" : "Tampilkan kata sandi"}
            disabled={rest.disabled}
            onClick={() => setShow((s) => !s)}
          >
            <Icon name={show ? "hidden" : "eye"} size={20} />
          </button>
        </div>
      )}
    </FieldShell>
  );
}

/** Search input with a leading icon and a clear button. `onValueChange` receives "" on clear. */
export function SearchField({
  label,
  hint,
  error,
  className,
  hideLabel,
  value,
  onValueChange,
  onChange,
  placeholder = "Cari…",
  ...rest
}: Common & Omit<InputHTMLAttributes<HTMLInputElement>, "type" | "value"> & { value: string; onValueChange?: (v: string) => void }) {
  const input = useRef<HTMLInputElement>(null);
  return (
    <FieldShell label={label} hint={hint} error={error} className={className} hideLabel={hideLabel}>
      {({ id, describedBy, invalid }) => (
        <div className="relative">
          <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-muted">
            <Icon name="search" size={20} />
          </span>
          <input
            {...rest}
            ref={input}
            id={id}
            type="search"
            value={value}
            placeholder={placeholder}
            aria-describedby={describedBy}
            aria-invalid={invalid || undefined}
            className={`${CONTROL} h-control pr-11 pl-10 [&::-webkit-search-cancel-button]:hidden`}
            onChange={(e) => {
              onChange?.(e);
              onValueChange?.(e.target.value);
            }}
            onKeyDown={(e) => {
              if (e.key === "Escape" && value) {
                e.preventDefault();
                onValueChange?.("");
              }
              rest.onKeyDown?.(e);
            }}
          />
          {value ? (
            <button
              type="button"
              aria-label="Hapus pencarian"
              title="Hapus pencarian"
              className="absolute inset-y-0 right-0 flex w-11 items-center justify-center rounded-md text-on-surface-variant hover:bg-surface-variant hover:text-on-surface"
              onClick={() => {
                onValueChange?.("");
                input.current?.focus();
              }}
            >
              <Icon name="close" size={16} />
            </button>
          ) : null}
        </div>
      )}
    </FieldShell>
  );
}

export function TextArea({ label, hint, error, success, required, className, hideLabel, ...rest }: Common & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const length = typeof rest.value === "string" ? rest.value.length : undefined;
  return (
    <FieldShell
      label={label}
      hint={
        rest.maxLength && length !== undefined ? (
          <span className="flex justify-between gap-2">
            <span>{hint}</span>
            <span className="tabular-nums" aria-live="off">
              {length}/{rest.maxLength}
            </span>
          </span>
        ) : (
          hint
        )
      }
      error={error}
      success={success}
      required={required}
      className={className}
      hideLabel={hideLabel}
    >
      {({ id, describedBy, invalid }) => (
        <textarea
          id={id}
          aria-describedby={describedBy}
          aria-invalid={invalid || undefined}
          aria-required={required || undefined}
          className={`${CONTROL} min-h-24 py-2`}
          {...rest}
        />
      )}
    </FieldShell>
  );
}

/** Native select (keyboard and screen-reader behaviour from the platform) with the shared frame and a chevron. */
export function SelectField({
  label,
  hint,
  error,
  required,
  className,
  hideLabel,
  options,
  placeholder,
  ...rest
}: Common & SelectHTMLAttributes<HTMLSelectElement> & { options: { value: string; label: string; disabled?: boolean }[]; placeholder?: string }) {
  return (
    <FieldShell label={label} hint={hint} error={error} required={required} className={className} hideLabel={hideLabel}>
      {({ id, describedBy, invalid }) => (
        <div className="relative">
          <select
            id={id}
            aria-describedby={describedBy}
            aria-invalid={invalid || undefined}
            aria-required={required || undefined}
            className={`${CONTROL} h-control cursor-pointer appearance-none pr-10`}
            {...rest}
          >
            {placeholder !== undefined ? <option value="">{placeholder}</option> : null}
            {options.map((o) => (
              <option key={o.value} value={o.value} disabled={o.disabled}>
                {o.label}
              </option>
            ))}
          </select>
          <span className="pointer-events-none absolute inset-y-0 right-3 flex items-center text-on-surface-variant">
            <Icon name="chevronDown" size={20} />
          </span>
        </div>
      )}
    </FieldShell>
  );
}

const CHECK_INPUT =
  "peer size-5 shrink-0 cursor-pointer appearance-none rounded-xs border-2 border-border-strong bg-surface " +
  "transition-colors duration-(--tt-motion-fast) hover:border-on-surface-variant " +
  "checked:border-primary checked:bg-primary hover:checked:border-primary-hover hover:checked:bg-primary-hover " +
  "disabled:cursor-not-allowed disabled:border-disabled-text disabled:bg-disabled-container disabled:checked:bg-disabled-text " +
  "aria-[invalid=true]:border-error";

export function Checkbox({
  label,
  checked,
  onChange,
  error,
  description,
  disabled,
  onBlur,
  name,
  required,
}: {
  label: ReactNode;
  checked: boolean;
  onChange: (v: boolean) => void;
  error?: string;
  description?: string;
  disabled?: boolean;
  onBlur?: () => void;
  name?: string;
  /** Shows the "*" marker and "(wajib)" in the accessible name, like the other fields. */
  required?: boolean;
}) {
  const id = useId();
  const describedBy = [error ? `${id}-err` : null, description ? `${id}-desc` : null].filter(Boolean).join(" ") || undefined;
  return (
    <div className="flex flex-col gap-1">
      <div className="flex items-start gap-3">
        {/* 20px box; the whole label is part of the target (clicking it toggles the box). */}
        <span className="relative mt-0.5 flex size-5 shrink-0 items-center justify-center">
          <input
            id={id}
            name={name}
            type="checkbox"
            className={CHECK_INPUT}
            checked={checked}
            disabled={disabled}
            aria-invalid={error ? true : undefined}
            aria-required={required || undefined}
            aria-describedby={describedBy}
            onChange={(e) => onChange(e.target.checked)}
            onBlur={onBlur}
          />
          <svg viewBox="0 0 24 24" className="pointer-events-none absolute size-4 text-on-primary opacity-0 peer-checked:opacity-100" aria-hidden="true">
            <path d="M5 12.5l4.5 4.5L19 7.5" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </span>
        <label htmlFor={id} className={`min-w-0 text-sm ${disabled ? "cursor-not-allowed text-disabled-text" : "cursor-pointer"}`}>
          {label}
          {required ? (
            <>
              <span aria-hidden="true" className="text-error">
                {" "}*
              </span>
              <SrOnly>(wajib)</SrOnly>
            </>
          ) : null}
          {description ? (
            <span id={`${id}-desc`} className="block text-xs text-muted">
              {description}
            </span>
          ) : null}
        </label>
      </div>
      {error ? (
        <p id={`${id}-err`} className="flex items-start gap-1 text-xs text-error">
          <Icon name="error" size={16} className="mt-px shrink-0" />
          <span>{error}</span>
        </p>
      ) : null}
    </div>
  );
}

/** Radio group (fieldset + legend). Arrow keys move between options natively. */
export function RadioGroup<T extends string>({
  label,
  name,
  value,
  onChange,
  options,
  error,
  hint,
  required,
  disabled,
  inline,
}: {
  label: string;
  name: string;
  value: T | "";
  onChange: (v: T) => void;
  options: { value: T; label: string; description?: string; disabled?: boolean }[];
  error?: string;
  hint?: string;
  required?: boolean;
  disabled?: boolean;
  inline?: boolean;
}) {
  const id = useId();
  return (
    <fieldset
      className="flex min-w-0 flex-col gap-2"
      aria-describedby={[error ? `${id}-err` : null, hint ? `${id}-hint` : null].filter(Boolean).join(" ") || undefined}
      aria-invalid={error ? true : undefined}
      disabled={disabled}
    >
      <legend className="mb-1 text-sm font-semibold">
        {label}
        {required ? (
          <>
            <span aria-hidden="true" className="text-error">
              {" "}*
            </span>
            <SrOnly>(wajib)</SrOnly>
          </>
        ) : null}
      </legend>
      <div className={inline ? "flex flex-wrap gap-x-6 gap-y-2" : "flex flex-col gap-2"}>
        {options.map((o) => {
          const oid = `${id}-${o.value}`;
          return (
            <div key={o.value} className="flex items-start gap-3">
              <span className="relative mt-0.5 flex size-5 shrink-0 items-center justify-center">
                <input
                  id={oid}
                  type="radio"
                  name={name}
                  value={o.value}
                  checked={value === o.value}
                  disabled={o.disabled}
                  onChange={() => onChange(o.value)}
                  className={`${CHECK_INPUT.replace("rounded-xs", "rounded-full")} checked:bg-surface hover:checked:bg-surface`}
                />
                <span className="pointer-events-none absolute size-2.5 rounded-full bg-primary opacity-0 peer-checked:opacity-100 peer-disabled:bg-disabled-text" aria-hidden="true" />
              </span>
              <label htmlFor={oid} className={`min-w-0 text-sm ${o.disabled || disabled ? "cursor-not-allowed text-disabled-text" : "cursor-pointer"}`}>
                {o.label}
                {o.description ? <span className="block text-xs text-muted">{o.description}</span> : null}
              </label>
            </div>
          );
        })}
      </div>
      {error ? (
        <p id={`${id}-err`} className="flex items-start gap-1 text-xs text-error">
          <Icon name="error" size={16} className="mt-px shrink-0" />
          <span>{error}</span>
        </p>
      ) : null}
      {hint ? (
        <p id={`${id}-hint`} className="text-xs text-muted">
          {hint}
        </p>
      ) : null}
    </fieldset>
  );
}

/** Accessible on/off switch (role="switch"). State is shown by position, colour and the "Aktif/Nonaktif" text. */
export function Toggle({
  label,
  checked,
  onChange,
  description,
  disabled,
  loading,
}: {
  label: string;
  checked: boolean;
  onChange: (v: boolean) => void;
  description?: string;
  disabled?: boolean;
  /** While true the switch is busy and ignores clicks (no double toggles). */
  loading?: boolean;
}) {
  const id = useId();
  return (
    <div className="flex items-center justify-between gap-4">
      <div className="min-w-0">
        <span id={`${id}-l`} className="text-sm font-semibold">
          {label}
        </span>
        {description ? (
          <p id={`${id}-d`} className="text-xs text-muted">
            {description}
          </p>
        ) : null}
      </div>
      <div className="flex shrink-0 items-center gap-2">
        <span aria-hidden="true" className={`text-xs font-semibold ${disabled ? "text-disabled-text" : checked ? "text-primary" : "text-muted"}`}>
          {checked ? "Aktif" : "Nonaktif"}
        </span>
        <button
          type="button"
          role="switch"
          aria-checked={checked}
          aria-labelledby={`${id}-l`}
          aria-describedby={description ? `${id}-d` : undefined}
          aria-busy={loading || undefined}
          disabled={disabled}
          onClick={() => {
            if (!loading) onChange(!checked);
          }}
          className={`tt-hit inline-flex h-7 w-12 shrink-0 items-center rounded-full border-2 transition-colors duration-(--tt-motion-fast) ease-standard ${
            checked ? "border-primary bg-primary hover:border-primary-hover hover:bg-primary-hover" : "border-border-strong bg-neutral-container hover:border-on-surface-variant"
          } disabled:cursor-not-allowed disabled:border-disabled-text disabled:bg-disabled-container ${loading ? "cursor-progress" : ""}`}
        >
          <span
            className={`inline-block size-5 rounded-full shadow-1 transition-transform duration-(--tt-motion-fast) ease-standard ${
              checked ? "translate-x-5 bg-on-primary" : "translate-x-0.5 bg-surface"
            }`}
          />
          <span className="sr-only">{checked ? "Aktif" : "Nonaktif"}</span>
        </button>
      </div>
    </div>
  );
}

/** Design-system name for {@link Toggle}. */
export const Switch = Toggle;

/** Comma/enter separated list input used for expertise, languages, benefits. */
export function TagsField({
  label,
  values,
  onChange,
  hint,
  error,
  placeholder,
  onBlur,
  name,
}: {
  label: string;
  values: string[];
  onChange: (v: string[]) => void;
  hint?: string;
  error?: string;
  placeholder?: string;
  onBlur?: () => void;
  /** Field key; lets {@link FormErrorSummary} focus this field. */
  name?: string;
}) {
  const [draft, setDraft] = useState("");
  const add = () => {
    const parts = draft
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean)
      .filter((s) => !values.includes(s));
    if (parts.length) onChange([...values, ...parts]);
    setDraft("");
  };
  return (
    <FieldShell label={label} hint={hint ?? "Tekan Enter atau koma untuk menambahkan."} error={error}>
      {({ id, describedBy, invalid }) => (
        <div className="flex flex-col gap-2">
          {values.length ? (
            <ul className="flex flex-wrap gap-2" aria-label={`${label} terpilih`}>
              {values.map((v) => (
                <li key={v} className="inline-flex h-chip items-center gap-1 rounded-full bg-primary-container pr-1 pl-3 text-xs font-semibold text-on-primary-container">
                  {v}
                  <button
                    type="button"
                    aria-label={`Hapus ${v}`}
                    className="tt-hit flex size-6 shrink-0 items-center justify-center rounded-full transition-colors duration-(--tt-motion-fast) hover:bg-secondary-container"
                    onClick={() => onChange(values.filter((x) => x !== v))}
                  >
                    <Icon name="close" size={16} />
                  </button>
                </li>
              ))}
            </ul>
          ) : null}
          <input
            id={id}
            name={name}
            className={`${CONTROL} h-control`}
            value={draft}
            placeholder={placeholder}
            aria-describedby={describedBy}
            aria-invalid={invalid || undefined}
            enterKeyHint="done"
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.key === ",") {
                e.preventDefault();
                add();
              }
            }}
            onBlur={() => {
              add();
              onBlur?.();
            }}
          />
        </div>
      )}
    </FieldShell>
  );
}

/**
 * Error summary at the top of long forms (design-system §4: forms with more than 4 fields).
 * `labels` maps field keys to visible labels. Each entry is a link that focuses its field: the
 * control with `name={key}` in the same form, otherwise the first invalid control.
 */
export function FormErrorSummary({ errors, labels, title }: { errors: Record<string, string>; labels?: Record<string, string>; title?: string }) {
  const entries = Object.entries(errors);
  if (!entries.length) return null;
  return (
    <div role="alert" className="rounded-md border border-error bg-error-container px-4 py-3 text-on-error-container" tabIndex={-1}>
      <p className="flex items-center gap-2 font-semibold">
        <Icon name="error" size={20} />
        {title ?? `Periksa kembali ${entries.length} isian berikut:`}
      </p>
      <ul className="mt-1 list-disc pl-9 text-sm">
        {entries.map(([k, v]) => (
          <li key={k}>
            <a
              href={`#${k}`}
              className="rounded-xs text-on-error-container underline underline-offset-2 hover:decoration-2"
              onClick={(e) => {
                e.preventDefault();
                focusSummaryField(e.currentTarget, k);
              }}
            >
              {labels?.[k] ? (
                <>
                  <span className="font-semibold">{labels[k]}:</span>{" "}
                </>
              ) : null}
              {v}
            </a>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Moves focus to the first invalid control inside `form`. */
function focusSummaryField(from: HTMLElement, key: string) {
  const scope: ParentNode = from.closest("form") ?? document;
  const byName = /^[\w-]+$/.test(key)
    ? Array.from(scope.querySelectorAll<HTMLElement>(`[name="${key}"]`)).find((el) => el.getAttribute("type") !== "hidden")
    : undefined;
  const target = byName ?? scope.querySelector<HTMLElement>('[aria-invalid="true"]');
  target?.focus();
}

export function focusFirstInvalid(form: HTMLElement | null) {
  if (!form) return;
  requestAnimationFrame(() => {
    const el = form.querySelector<HTMLElement>('[aria-invalid="true"]');
    el?.focus();
  });
}
