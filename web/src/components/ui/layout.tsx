"use client";

import { useId, useRef, type KeyboardEvent, type ReactNode } from "react";
import { Icon } from "./icon";

export function PageHeader({ title, description, actions, badge }: { title: string; description?: ReactNode; actions?: ReactNode; badge?: ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-start justify-between gap-4">
      <div className="min-w-0">
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="text-2xl leading-8 font-bold break-words">{title}</h1>
          {badge}
        </div>
        {description ? <div className="mt-1 max-w-[72ch] text-muted">{description}</div> : null}
      </div>
      {actions ? <div className="flex flex-wrap gap-2">{actions}</div> : null}
    </div>
  );
}

export function Card({
  title,
  children,
  actions,
  className,
  variant = "surface",
}: {
  title?: ReactNode;
  children: ReactNode;
  actions?: ReactNode;
  className?: string;
  /** surface (default), sage = secondaryContainer panel, highlight = primaryContainer. Containers keep a border for shape on cream. */
  variant?: "surface" | "sage" | "highlight";
}) {
  const tone =
    variant === "sage"
      ? "bg-secondary-container text-on-secondary-container border border-border"
      : variant === "highlight"
        ? "bg-primary-container text-on-primary-container border border-border"
        : "bg-surface shadow-1";
  return (
    <section className={`min-w-0 rounded-lg p-4 ${tone} ${className ?? ""}`}>
      {title || actions ? (
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          {title ? <h2 className="text-base font-semibold">{title}</h2> : <span />}
          {actions}
        </div>
      ) : null}
      {children}
    </section>
  );
}

export const STAT_UNAVAILABLE = "Data tidak tersedia";

/**
 * Statistic card (design-system: displaySmall number). When `value` is null/undefined/"" the card
 * says so explicitly ("Data tidak tersedia") instead of showing 0 or an invented number.
 */
export function StatCard({
  label,
  value,
  hint,
  icon,
  unavailableReason,
}: {
  label: string;
  value: ReactNode | null | undefined;
  hint?: ReactNode;
  icon?: string;
  /** Optional explanation shown when the value is missing. */
  unavailableReason?: string;
}) {
  const missing = value === null || value === undefined || value === "";
  return (
    <div className="flex min-w-0 flex-col rounded-lg bg-surface p-4 shadow-1">
      <div className="flex items-start justify-between gap-2">
        <p className="text-sm text-muted">{label}</p>
        {icon ? (
          <span className="flex size-9 shrink-0 items-center justify-center rounded-full bg-tertiary-container text-on-tertiary-container" aria-hidden="true">
            <Icon name={icon} size={20} />
          </span>
        ) : null}
      </div>
      {missing ? (
        <>
          <p className="mt-1 flex items-center gap-1.5 text-base font-semibold text-on-surface-variant">
            <Icon name="info" size={20} />
            {STAT_UNAVAILABLE}
          </p>
          {unavailableReason ? <p className="mt-1 text-xs text-muted">{unavailableReason}</p> : null}
        </>
      ) : (
        <>
          <p className="mt-1 text-[28px] leading-9 font-bold break-words tabular-nums sm:text-4xl sm:leading-[44px]">{value}</p>
          {hint ? <p className="mt-1 text-xs text-muted">{hint}</p> : null}
        </>
      )}
    </div>
  );
}

/** Kept for existing callers: a {@link StatCard} without an icon. */
export function KpiCard({ label, value, hint }: { label: string; value: ReactNode | null | undefined; hint?: ReactNode }) {
  return <StatCard label={label} value={value} hint={hint} />;
}

export function Toolbar({ children }: { children: ReactNode }) {
  return <div className="mb-4 flex flex-wrap items-end gap-3">{children}</div>;
}

const tabId = (base: string, value: string) => `${base}-tab-${value}`;
const panelId = (base: string) => `${base}-panel`;

/**
 * WAI-ARIA tabs with arrow-key navigation. Pass the same `id` to {@link TabPanel} around the
 * content so every tab points to its panel (`aria-controls`) and the panel is named by the
 * selected tab.
 */
export function Tabs<T extends string>({
  tabs,
  value,
  onChange,
  label,
  id: idProp,
}: {
  tabs: { value: T; label: string }[];
  value: T;
  onChange: (v: T) => void;
  label: string;
  /** Shared with the {@link TabPanel} that shows the selected tab's content. */
  id?: string;
}) {
  const autoId = useId();
  const id = idProp ?? autoId;
  const refs = useRef<(HTMLButtonElement | null)[]>([]);
  const onKey = (e: KeyboardEvent, i: number) => {
    let n = i;
    if (e.key === "ArrowRight") n = (i + 1) % tabs.length;
    else if (e.key === "ArrowLeft") n = (i - 1 + tabs.length) % tabs.length;
    else if (e.key === "Home") n = 0;
    else if (e.key === "End") n = tabs.length - 1;
    else return;
    e.preventDefault();
    onChange(tabs[n].value);
    refs.current[n]?.focus();
  };
  return (
    <div role="tablist" aria-label={label} className="mb-4 flex gap-1 overflow-x-auto border-b border-border">
      {tabs.map((t, i) => {
        const selected = t.value === value;
        return (
          <button
            key={t.value}
            ref={(el) => {
              refs.current[i] = el;
            }}
            id={tabId(id, t.value)}
            role="tab"
            type="button"
            aria-selected={selected}
            aria-controls={idProp ? panelId(id) : undefined}
            tabIndex={selected ? 0 : -1}
            onKeyDown={(e) => onKey(e, i)}
            onClick={() => onChange(t.value)}
            className={`-mb-px h-control shrink-0 rounded-t-md border-b-2 px-4 text-sm font-semibold whitespace-nowrap transition-colors duration-(--tt-motion-fast) ${
              selected ? "border-primary text-primary" : "border-transparent text-muted hover:bg-surface-variant hover:text-on-surface"
            }`}
          >
            {t.label}
          </button>
        );
      })}
    </div>
  );
}

/** Content of the selected tab: `tabsId` and `value` are the `id` and `value` given to {@link Tabs}. */
export function TabPanel({ tabsId, value, children }: { tabsId: string; value: string; children: ReactNode }) {
  return (
    <div role="tabpanel" id={panelId(tabsId)} aria-labelledby={tabId(tabsId, value)} className="min-w-0">
      {children}
    </div>
  );
}

export function DefinitionList({ items }: { items: { label: string; value: ReactNode }[] }) {
  return (
    <dl className="grid grid-cols-1 gap-x-6 gap-y-3 sm:grid-cols-[max-content_1fr]">
      {items.map((it) => (
        <div key={it.label} className="contents">
          <dt className="text-sm font-semibold text-muted">{it.label}</dt>
          <dd className="min-w-0 break-words">{it.value}</dd>
        </div>
      ))}
    </dl>
  );
}
