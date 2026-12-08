// Server-safe button styles (no "use client"): usable from server components such as the landing page (TT-040).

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
