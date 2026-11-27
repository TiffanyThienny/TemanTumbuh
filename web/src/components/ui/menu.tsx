"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { Icon } from "./icon";
import { Portal, useAnchoredPosition } from "./popover";

export interface MenuAction {
  label: string;
  onSelect: () => void;
  icon?: string;
  destructive?: boolean;
  disabled?: boolean;
}

/**
 * Action menu (menu button pattern). Enter/Space/ArrowDown open on the first item, ArrowUp on the
 * last; arrows/Home/End move; Escape or Tab closes and focus returns to the trigger.
 * Rendered in a portal with viewport-aware placement (never clipped by tables or cards).
 */
export function Menu({
  label,
  items,
  trigger,
  align = "end",
  header,
  triggerClassName,
}: {
  /** Accessible name of the trigger, e.g. "Aksi untuk Materi A". */
  label: string;
  items: MenuAction[];
  /** Visible trigger content; defaults to a kebab icon. */
  trigger?: ReactNode;
  align?: "start" | "end";
  /** Non-interactive content above the items (e.g. the signed-in email in the account menu). */
  header?: ReactNode;
  /** Replaces the default compact trigger styling. */
  triggerClassName?: string;
}) {
  const id = useId();
  const button = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLUListElement>(null);
  const [open, setOpen] = useState(false);
  const [focusIndex, setFocusIndex] = useState(0);
  const pos = useAnchoredPosition(button, open, { preferredHeight: 320, minWidth: 200, align });

  const enabled = items.map((it, i) => (it.disabled ? -1 : i)).filter((i) => i >= 0);
  const close = (returnFocus = true) => {
    setOpen(false);
    if (returnFocus) button.current?.focus();
  };

  useEffect(() => {
    if (!open) return;
    menu.current?.querySelector<HTMLElement>(`[data-index="${focusIndex}"]`)?.focus();
  }, [open, focusIndex]);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      const t = e.target as Node;
      if (button.current?.contains(t) || menu.current?.contains(t)) return;
      setOpen(false);
    };
    document.addEventListener("mousedown", onDown);
    return () => document.removeEventListener("mousedown", onDown);
  }, [open]);

  const openAt = (which: "first" | "last") => {
    if (!enabled.length) return;
    setFocusIndex(which === "first" ? enabled[0] : enabled[enabled.length - 1]);
    setOpen(true);
  };

  const move = (step: 1 | -1) => {
    const at = enabled.indexOf(focusIndex);
    setFocusIndex(enabled[(at + step + enabled.length) % enabled.length]);
  };

  return (
    <>
      <button
        ref={button}
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? id : undefined}
        aria-label={label}
        title={trigger ? undefined : label}
        className={
          triggerClassName ??
          "inline-flex h-control-sm min-w-control-sm items-center justify-center gap-1 rounded-md px-2 text-sm font-semibold text-on-surface transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant active:bg-neutral-container aria-expanded:bg-surface-variant"
        }
        onClick={() => (open ? close(false) : openAt("first"))}
        onKeyDown={(e) => {
          if (e.key === "ArrowDown") {
            e.preventDefault();
            openAt("first");
          } else if (e.key === "ArrowUp") {
            e.preventDefault();
            openAt("last");
          }
        }}
      >
        {trigger ?? <Icon name="more" size={20} />}
      </button>
      {open ? (
        <Portal>
          <ul
            ref={menu}
            id={id}
            role="menu"
            aria-label={label}
            style={pos.style}
            className="tt-anim-pop z-[80] overflow-y-auto rounded-sm border border-border bg-surface p-1 shadow-2"
            onKeyDown={(e) => {
              if (e.key === "ArrowDown") {
                e.preventDefault();
                move(1);
              } else if (e.key === "ArrowUp") {
                e.preventDefault();
                move(-1);
              } else if (e.key === "Home") {
                e.preventDefault();
                setFocusIndex(enabled[0]);
              } else if (e.key === "End") {
                e.preventDefault();
                setFocusIndex(enabled[enabled.length - 1]);
              } else if (e.key === "Escape") {
                e.preventDefault();
                e.stopPropagation();
                close();
              } else if (e.key === "Tab") {
                setOpen(false);
              }
            }}
          >
            {header ? (
              <li role="presentation" className="border-b border-border px-3 pt-2 pb-2 text-xs text-muted">
                {header}
              </li>
            ) : null}
            {items.map((it, i) => (
              <li key={it.label} role="none">
                <button
                  type="button"
                  role="menuitem"
                  data-index={i}
                  tabIndex={-1}
                  disabled={it.disabled}
                  aria-disabled={it.disabled || undefined}
                  onClick={() => {
                    close();
                    it.onSelect();
                  }}
                  className={`flex min-h-11 w-full items-center gap-2 rounded-sm px-3 text-left text-sm transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant focus-visible:bg-surface-variant disabled:cursor-not-allowed disabled:text-disabled-text disabled:hover:bg-transparent ${
                    it.destructive ? "text-error" : "text-on-surface"
                  }`}
                >
                  {it.icon ? <Icon name={it.icon} size={20} /> : null}
                  {it.label}
                </button>
              </li>
            ))}
          </ul>
        </Portal>
      ) : null}
    </>
  );
}
