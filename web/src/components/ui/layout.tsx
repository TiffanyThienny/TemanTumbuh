"use client";

import { useId, useRef, type KeyboardEvent, type ReactNode } from "react";
import { Icon } from "./icon";

export function PageHeader({ title, description, actions, badge }: { title: string; description?: ReactNode; actions?: ReactNode; badge?: ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
      <div className="min-w-0">
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="font-friendly text-[28px] leading-9 font-extrabold break-words">{title}</h1>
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
        : "bg-surface border border-border shadow-1";
  return (
    <section className={`min-w-0 rounded-xl p-5 ${tone} ${className ?? ""}`}>
      {title || actions ? (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          {title ? <h2 className="font-friendly text-lg leading-7 font-bold">{title}</h2> : <span />}
          {actions}
        </div>
      ) : null}
      {children}
    </section>
  );
}

export const STAT_UNAVAILABLE = "Data tidak tersedia";

export type StatTone = "primary" | "mustard" | "terracotta" | "info" | "sage";

const STAT_TONES: Record<StatTone, string> = {
  primary: "bg-primary-container text-on-primary-container",
  mustard: "bg-tertiary-container text-on-tertiary-container",
  terracotta: "bg-accent-container text-on-accent-container",
  info: "bg-info-container text-on-info-container",
  sage: "bg-secondary-container text-on-secondary-container",
};

/** Default tone per icon, so a row of cards is never one flat colour (TT-044). */
const ICON_TONES: Record<string, StatTone> = {
  book: "primary",
  users: "primary",
  user: "primary",
  schedule: "mustard",
  wallet: "mustard",
  calendar: "terracotta",
  receipt: "terracotta",
  chart: "info",
  card: "info",
  shield: "sage",
};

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
  tone,
}: {
  label: string;
  value: ReactNode | null | undefined;
  hint?: ReactNode;
  icon?: string;
  /** Optional explanation shown when the value is missing. */
  unavailableReason?: string;
  /** Icon tile colour; defaults by icon. */
  tone?: StatTone;
}) {
  const missing = value === null || value === undefined || value === "";
  const t = STAT_TONES[tone ?? (icon ? ICON_TONES[icon] : undefined) ?? "primary"];
  return (
    <div className="flex min-w-0 flex-col rounded-xl border border-border bg-surface p-5 shadow-1 transition-shadow duration-(--tt-motion-base) hover:shadow-2">
      <div className="flex items-center gap-3">
        {icon ? (
          <span className={`flex size-11 shrink-0 items-center justify-center rounded-lg ${t}`} aria-hidden="true">
            <Icon name={icon} size={22} />
          </span>
        ) : null}
        <p className="min-w-0 text-sm font-semibold text-on-surface-variant">{label}</p>
      </div>
      {missing ? (
        <>
          <p className="mt-4 flex items-center gap-1.5 text-base font-semibold text-on-surface-variant">
            <Icon name="info" size={20} />
            {STAT_UNAVAILABLE}
          </p>
          {unavailableReason ? <p className="mt-1 text-xs text-muted">{unavailableReason}</p> : null}
        </>
      ) : (
        <>
          <p className="mt-4 font-friendly text-[30px] leading-9 font-extrabold break-words tabular-nums sm:text-4xl sm:leading-[44px]">{value}</p>
          {hint ? <p className="mt-1 text-xs text-muted">{hint}</p> : null}
        </>
      )}
    </div>
  );
}

/**
 * Welcome banner at the top of a dashboard (TT-044, revised): a light cream card with soft mustard,
 * terracotta and sage shapes (decorative, wide screens only); text in Warm Cocoa.
 */
export function HeroBanner({
  eyebrow,
  title,
  description,
  actions,
  aside,
}: {
  eyebrow?: ReactNode;
  title: string;
  description?: ReactNode;
  actions?: ReactNode;
  /** Optional content on the right (e.g. a short summary). */
  aside?: ReactNode;
}) {
  return (
    <section className="relative mb-8 overflow-hidden rounded-2xl border border-border bg-surface p-6 shadow-1 sm:p-8">
      <svg className="pointer-events-none absolute top-0 right-0 hidden h-full w-[360px] lg:block" viewBox="0 0 360 220" preserveAspectRatio="xMaxYMid slice" aria-hidden="true">
        <circle cx="300" cy="40" r="70" className="fill-tertiary-container" opacity="0.7" />
        <circle cx="190" cy="150" r="20" className="fill-accent-decor" opacity="0.55" />
        <circle cx="330" cy="190" r="46" className="fill-secondary-container" />
        <circle cx="240" cy="70" r="8" className="fill-accent-decor" opacity="0.7" />
      </svg>
      <div className="relative flex flex-wrap items-end justify-between gap-6">
        <div className="max-w-2xl min-w-0 lg:pr-48">
          {eyebrow ? <p className="mb-1 text-sm font-bold tracking-wide text-accent uppercase">{eyebrow}</p> : null}
          <h1 className="font-friendly text-3xl leading-10 font-extrabold break-words sm:text-[34px]">{title}</h1>
          {description ? <div className="mt-2 text-[15px] leading-6 text-on-surface-variant">{description}</div> : null}
          {actions ? <div className="mt-5 flex flex-wrap gap-2">{actions}</div> : null}
        </div>
        {aside ? <div className="relative min-w-0">{aside}</div> : null}
      </div>
    </section>
  );
}

/** Section heading inside a page (h2) with an optional action on the right. */
export function SectionTitle({ id, children, action }: { id?: string; children: ReactNode; action?: ReactNode }) {
  return (
    <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
      <h2 id={id} className="font-friendly text-lg leading-7 font-bold">
        {children}
      </h2>
      {action}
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
