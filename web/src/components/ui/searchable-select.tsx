"use client";

import { useEffect, useId, useMemo, useRef, useState } from "react";
import { CONTROL, FieldShell } from "./field";
import { Icon } from "./icon";
import { Portal, useAnchoredPosition } from "./popover";

export interface SelectOption {
  value: string;
  label: string;
  /** Extra text shown under the label and searched too. */
  description?: string;
  disabled?: boolean;
}

/** Case- and accent-insensitive match on label + description. */
export function filterOptions(options: SelectOption[], query: string): SelectOption[] {
  const norm = (s: string) => s.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase();
  const q = norm(query.trim());
  if (!q) return options;
  return options.filter((o) => norm(`${o.label} ${o.description ?? ""}`).includes(q));
}

/**
 * Searchable dropdown (WAI-ARIA 1.2 combobox with a listbox popup).
 * Keyboard: ArrowDown/ArrowUp open and move, Home/End jump, Enter selects, Escape closes
 * (a second Escape restores the selected label), Tab closes and moves on. Typing filters.
 * The list is rendered in a portal with viewport-aware placement, so containers never clip it.
 */
export function SearchableSelect({
  label,
  options,
  value,
  onChange,
  placeholder = "Pilih…",
  hint,
  error,
  required,
  disabled,
  className,
  hideLabel,
  emptyText = "Tidak ada pilihan yang cocok.",
  clearable,
  onBlur,
  name,
}: {
  label: string;
  options: SelectOption[];
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  hint?: string;
  error?: string;
  required?: boolean;
  disabled?: boolean;
  className?: string;
  hideLabel?: boolean;
  emptyText?: string;
  /** Shows a clear button when a value is selected. */
  clearable?: boolean;
  onBlur?: () => void;
  name?: string;
}) {
  const listId = useId();
  const wrap = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const selected = options.find((o) => o.value === value);
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState<string | null>(null); // null = not typing, show selected label
  const [active, setActive] = useState(-1);
  const filtered = useMemo(() => filterOptions(options, query ?? ""), [options, query]);
  const pos = useAnchoredPosition(wrap, open, { preferredHeight: 288 });

  const enabledIndex = (from: number, step: 1 | -1) => {
    for (let i = from; i >= 0 && i < filtered.length; i += step) if (!filtered[i].disabled) return i;
    return -1;
  };

  const openList = (start?: "first" | "last" | "selected") => {
    if (disabled) return;
    setOpen(true);
    const sel = filtered.findIndex((o) => o.value === value);
    setActive(start === "last" ? enabledIndex(filtered.length - 1, -1) : start === "first" || sel < 0 ? enabledIndex(0, 1) : sel);
  };

  const close = (restore = true) => {
    setOpen(false);
    setActive(-1);
    if (restore) setQuery(null);
  };

  const choose = (o: SelectOption | undefined) => {
    if (!o || o.disabled) return;
    onChange(o.value);
    close();
  };

  // Outside click closes (the list lives in a portal, so check both nodes).
  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      const t = e.target as Node;
      if (wrap.current?.contains(t) || list.current?.contains(t)) return;
      close();
    };
    document.addEventListener("mousedown", onDown);
    return () => document.removeEventListener("mousedown", onDown);
  }, [open]);

  // Keep the active option visible.
  useEffect(() => {
    if (!open || active < 0) return;
    const el = list.current?.querySelector<HTMLElement>(`[data-index="${active}"]`);
    el?.scrollIntoView?.({ block: "nearest" });
  }, [active, open]);

  const onKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    switch (e.key) {
      case "ArrowDown":
        e.preventDefault();
        if (!open) openList(e.altKey ? "selected" : undefined);
        else setActive((a) => (enabledIndex(a + 1, 1) === -1 ? a : enabledIndex(a + 1, 1)));
        break;
      case "ArrowUp":
        e.preventDefault();
        if (!open) openList("last");
        else setActive((a) => (enabledIndex(a - 1, -1) === -1 ? a : enabledIndex(a - 1, -1)));
        break;
      case "Home":
        if (open) {
          e.preventDefault();
          setActive(enabledIndex(0, 1));
        }
        break;
      case "End":
        if (open) {
          e.preventDefault();
          setActive(enabledIndex(filtered.length - 1, -1));
        }
        break;
      case "Enter":
        if (open) {
          e.preventDefault();
          choose(filtered[active]);
        }
        break;
      case "Escape":
        if (open) {
          e.preventDefault();
          e.stopPropagation(); // do not close a surrounding dialog
          close();
        } else if (query !== null) {
          e.preventDefault();
          setQuery(null);
        }
        break;
      case "Tab":
        if (open) close();
        break;
    }
  };

  const activeId = open && active >= 0 && filtered[active] ? `${listId}-opt-${active}` : undefined;

  return (
    <FieldShell label={label} hint={hint} error={error} required={required} className={className} hideLabel={hideLabel}>
      {({ id, describedBy, invalid }) => (
        <div ref={wrap} className="relative">
          <input
            ref={input}
            id={id}
            name={name}
            type="text"
            role="combobox"
            autoComplete="off"
            aria-autocomplete="list"
            aria-expanded={open}
            aria-controls={listId}
            aria-activedescendant={activeId}
            aria-describedby={describedBy}
            aria-invalid={invalid || undefined}
            aria-required={required || undefined}
            disabled={disabled}
            placeholder={selected ? selected.label : placeholder}
            value={query ?? selected?.label ?? ""}
            className={`${CONTROL} h-control cursor-pointer pr-10 ${clearable && selected ? "pr-20" : ""}`}
            onChange={(e) => {
              setQuery(e.target.value);
              if (!open) setOpen(true);
              setActive(0);
            }}
            onClick={() => (open ? close() : openList())}
            onKeyDown={onKeyDown}
            onBlur={(e) => {
              const next = e.relatedTarget as Node | null;
              if (next && (wrap.current?.contains(next) || list.current?.contains(next))) return;
              if (open) close();
              else setQuery(null);
              onBlur?.();
            }}
          />
          {clearable && selected && !disabled ? (
            <button
              type="button"
              aria-label={`Hapus pilihan ${label}`}
              title="Hapus pilihan"
              className="absolute inset-y-0 right-9 flex w-9 items-center justify-center rounded-md text-on-surface-variant hover:bg-surface-variant hover:text-on-surface"
              onClick={() => {
                onChange("");
                setQuery(null);
                input.current?.focus();
              }}
            >
              <Icon name="close" size={16} />
            </button>
          ) : null}
          <span
            className={`pointer-events-none absolute inset-y-0 right-3 flex items-center transition-transform duration-(--tt-motion-base) ${
              disabled ? "text-disabled-text" : "text-on-surface-variant"
            } ${open ? "rotate-180" : ""}`}
            aria-hidden="true"
          >
            <Icon name="chevronDown" size={20} />
          </span>
          {open ? (
            <Portal>
              <ul
                ref={list}
                id={listId}
                role="listbox"
                aria-label={label}
                style={pos.style}
                className="tt-anim-pop z-[80] overflow-y-auto rounded-sm border border-border bg-surface p-1 shadow-2"
              >
                {filtered.length === 0 ? (
                  <li role="presentation" className="px-3 py-3 text-sm text-muted">
                    {emptyText}
                  </li>
                ) : (
                  filtered.map((o, i) => {
                    const isSelected = o.value === value;
                    const isActive = i === active;
                    return (
                      <li
                        key={o.value}
                        id={`${listId}-opt-${i}`}
                        data-index={i}
                        role="option"
                        aria-selected={isSelected}
                        aria-disabled={o.disabled || undefined}
                        // Keep focus in the input (pointer users).
                        onMouseDown={(e) => e.preventDefault()}
                        onMouseEnter={() => !o.disabled && setActive(i)}
                        onClick={() => choose(o)}
                        className={`flex min-h-12 items-center gap-2 rounded-sm px-3 py-2 text-sm ${
                          o.disabled
                            ? "cursor-not-allowed text-disabled-text"
                            : isActive
                              ? "cursor-pointer bg-surface-variant outline-2 -outline-offset-2 outline-focus-ring"
                              : "cursor-pointer"
                        } ${isSelected ? "font-semibold text-on-primary-container" : ""}`}
                      >
                        <span className="flex size-5 shrink-0 items-center justify-center text-primary" aria-hidden="true">
                          {isSelected ? <Icon name="check" size={20} /> : null}
                        </span>
                        <span className="min-w-0">
                          <span className="block">{o.label}</span>
                          {o.description ? <span className="block text-xs font-normal text-muted">{o.description}</span> : null}
                        </span>
                      </li>
                    );
                  })
                )}
              </ul>
            </Portal>
          ) : null}
        </div>
      )}
    </FieldShell>
  );
}
