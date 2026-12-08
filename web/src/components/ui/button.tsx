"use client";

import type { ButtonHTMLAttributes, ReactNode } from "react";
import Link from "next/link";
import { Icon } from "./icon";
import { SrOnly } from "./sr-only";

export { buttonClasses, type ButtonSize, type ButtonVariant } from "./button-styles";
import { buttonClasses, type ButtonSize, type ButtonVariant } from "./button-styles";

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
