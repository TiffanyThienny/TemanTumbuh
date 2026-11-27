"use client";

import type { ButtonHTMLAttributes, ReactNode } from "react";
import Link from "next/link";
import { Icon } from "./icon";
import { SrOnly } from "./sr-only";

/**
 * Button variants (design-system §4 Buttons). `ghost` and `text` are the same low-emphasis style;
 * `text` is the name used in the design brief, `ghost` stays for existing callers.
 */
export type ButtonVariant = "primary" | "secondary" | "destructive" | "ghost" | "text" | "tonal";
export type ButtonSize = "md" | "sm";

const BASE =
  "relative inline-flex items-center justify-center gap-2 rounded-md font-semibold text-sm whitespace-nowrap select-none " +
  "transition-[background-color,color,border-color,box-shadow,transform] duration-(--tt-motion-fast) ease-standard " +
  "motion-safe:active:scale-[0.98]";

const VARIANT: Record<ButtonVariant, string> = {
  primary: "bg-primary text-on-primary hover:bg-primary-hover active:bg-primary-hover aria-pressed:bg-primary-hover",
  secondary:
    "bg-surface text-primary border border-border-strong hover:bg-surface-variant active:bg-neutral-container active:text-primary-hover aria-pressed:bg-primary-container aria-pressed:text-on-primary-container aria-pressed:border-primary",
  destructive: "bg-error text-on-error hover:bg-on-error-container active:bg-on-error-container",
  ghost:
    "bg-transparent text-primary hover:bg-surface-variant active:bg-neutral-container active:text-primary-hover aria-pressed:bg-primary-container aria-pressed:text-on-primary-container",
  text: "bg-transparent text-primary hover:bg-surface-variant active:bg-neutral-container active:text-primary-hover aria-pressed:bg-primary-container aria-pressed:text-on-primary-container",
  tonal: "bg-primary-container text-on-primary-container hover:bg-secondary-container active:bg-secondary-container",
};

/** Disabled: disabledContainer fill, disabledText, no hover or pressed feedback (it has no action). */
const DISABLED = "bg-disabled-container text-disabled-text border border-transparent cursor-not-allowed active:scale-100";

const SIZE: Record<ButtonSize, string> = {
  md: "h-control min-w-control px-5",
  sm: "h-control-sm min-w-control-sm px-3",
};

export function buttonClasses(variant: ButtonVariant = "primary", size: ButtonSize = "md", disabled = false) {
  return [BASE, SIZE[size], disabled ? DISABLED : VARIANT[variant]].join(" ");
}

export function Spinner({ size = 20, className }: { size?: number; className?: string }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" className={`motion-safe:animate-spin ${className ?? ""}`} aria-hidden="true">
      <circle cx="12" cy="12" r="9" stroke="currentColor" strokeOpacity="0.25" strokeWidth="3" fill="none" />
      <path d="M21 12a9 9 0 0 0-9-9" stroke="currentColor" strokeWidth="3" fill="none" strokeLinecap="round" />
    </svg>
  );
}

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  /** Shows a spinner, keeps the width and blocks repeated clicks/submits until it is false again. */
  loading?: boolean;
  icon?: string;
  /** When set, the button is visibly disabled and the reason is exposed as a tooltip + accessible description. */
  disabledReason?: string;
  children?: ReactNode;
  ref?: React.Ref<HTMLButtonElement>;
}

export function Button({
  variant = "primary",
  size = "md",
  loading = false,
  icon,
  disabledReason,
  disabled,
  className,
  children,
  type = "button",
  onClick,
  ...rest
}: ButtonProps) {
  const isDisabled = Boolean(disabled || disabledReason);
  return (
    <button
      type={type}
      className={`${buttonClasses(variant, size, isDisabled)} ${loading ? "cursor-progress" : ""} ${className ?? ""}`}
      // Disabled-with-reason stays focusable (aria-disabled) so keyboard users can read why.
      disabled={disabled && !disabledReason ? true : undefined}
      aria-disabled={isDisabled || loading ? true : undefined}
      aria-busy={loading || undefined}
      title={disabledReason}
      onClick={(e) => {
        // Also cancels implicit form submission (Enter in a field), so a busy form cannot submit twice.
        if (isDisabled || loading) {
          e.preventDefault();
          return;
        }
        onClick?.(e);
      }}
      {...rest}
    >
      {loading ? (
        <>
          <span className="absolute inset-0 flex items-center justify-center">
            <Spinner />
          </span>
          <span className="sr-only">Memproses…</span>
          {/* Keeps the button width stable while loading. */}
          <span aria-hidden="true" className="invisible inline-flex items-center gap-2">
            {icon ? <Icon name={icon} size={20} /> : null}
            {children}
          </span>
        </>
      ) : (
        <>
          {icon ? <Icon name={icon} size={20} /> : null}
          {children}
        </>
      )}
      {disabledReason ? (
        <>
          <span className="sr-only">.</span>
          <SrOnly>{disabledReason}</SrOnly>
        </>
      ) : null}
    </button>
  );
}

export interface IconButtonProps extends Omit<ButtonProps, "children" | "icon"> {
  icon: string;
  /** Accessible name (required: icon-only buttons have no visible text). */
  label: string;
  /** Shows the label as a tooltip too (default true). */
  tooltip?: boolean;
}

/** Icon-only button: 36px visual (44px on touch breakpoints), accessible name required. */
export function IconButton({ icon, label, tooltip = true, variant = "ghost", size = "md", className, ...rest }: IconButtonProps) {
  return (
    <Button
      variant={variant}
      size={size}
      aria-label={label}
      title={tooltip && !rest.disabledReason ? label : undefined}
      className={`size-icon-button min-w-0 px-0 ${variant === "ghost" || variant === "text" ? "text-on-surface hover:text-on-surface" : ""} ${className ?? ""}`}
      {...rest}
    >
      <Icon name={icon} size={20} />
    </Button>
  );
}

export function LinkButton({
  href,
  variant = "primary",
  size = "md",
  icon,
  children,
  className,
}: {
  href: string;
  variant?: ButtonVariant;
  size?: ButtonSize;
  icon?: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <Link href={href} className={`${buttonClasses(variant, size)} ${className ?? ""}`}>
      {icon ? <Icon name={icon} size={20} /> : null}
      {children}
    </Link>
  );
}
