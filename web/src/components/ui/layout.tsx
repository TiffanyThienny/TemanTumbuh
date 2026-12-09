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
  icon,
}: {
  title?: ReactNode;
  children: ReactNode;
  actions?: ReactNode;
  className?: string;
  /** surface (default), sage = secondaryContainer panel, highlight = primaryContainer, deep = inverse surface (charts). */
  variant?: "surface" | "sage" | "highlight" | "deep";
  /** Optional outline icon before the title (20px). */
  icon?: string;
}) {
  const tone =
    variant === "sage"
      ? "bg-secondary-container text-on-secondary-container"
      : variant === "highlight"
        ? "bg-primary-container text-on-primary-container"
        : variant === "deep"
          ? "bg-inverse-surface text-inverse-on-surface"
          : "bg-surface border border-border shadow-1";
  return (
    <section className={`min-w-0 rounded-xl p-5 ${tone} ${className ?? ""}`}>
      {title || actions ? (
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          {title ? (
            <h2 className="flex items-center gap-2 font-friendly text-base leading-6 font-bold">
              {icon ? <Icon name={icon} size={18} className="shrink-0 opacity-80" /> : null}
              {title}
            </h2>
          ) : (
            <span />
          )}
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
 * Statistic card (TT-045 compact revision): icon tile on the left, label and number on the right, an
 * optional short chip and one-line hint. `highlight` fills the card with the sage container (one per row).
 * When `value` is null/undefined/"" the card says so explicitly ("Data tidak tersedia") instead of
 * showing 0 or an invented number.
 */
export function StatCard({
  label,
  value,
  hint,
  icon,
  unavailableReason,
  tone,
  chip,
  highlight = false,
}: {
  label: string;
  value: ReactNode | null | undefined;
  hint?: ReactNode;
  icon?: string;
  /** Optional explanation shown when the value is missing. */
  unavailableReason?: string;
  /** Icon tile colour; defaults by icon. */
  tone?: StatTone;
  /** Short pill next to the number (a few words). */
  chip?: ReactNode;
  /** Filled card (use for the first, most important figure of a row). */
  highlight?: boolean;
}) {
  const missing = value === null || value === undefined || value === "";
  const t = highlight ? "bg-surface text-primary" : STAT_TONES[tone ?? (icon ? ICON_TONES[icon] : undefined) ?? "primary"];
  return (
    <div
      className={`flex min-w-0 flex-col rounded-xl p-4 transition-shadow duration-(--tt-motion-base) hover:shadow-2 ${
        highlight ? "bg-primary-container text-on-primary-container shadow-1" : "border border-border bg-surface shadow-1"
      }`}
    >
      <div className="flex min-w-0 items-start gap-3">
        {icon ? (
          <span className={`flex size-10 shrink-0 items-center justify-center rounded-lg ${t}`} aria-hidden="true">
            <Icon name={icon} size={20} />
          </span>
        ) : null}
        <div className="min-w-0 flex-1">
          <p className={`truncate text-[13px] leading-5 font-semibold ${highlight ? "" : "text-on-surface-variant"}`}>{label}</p>
          {missing ? (
            <>
              <p className="mt-1 flex items-center gap-1.5 text-sm font-semibold">
                <Icon name="info" size={16} />
                {STAT_UNAVAILABLE}
              </p>
              {unavailableReason ? <p className="mt-0.5 text-xs text-muted">{unavailableReason}</p> : null}
            </>
          ) : (
            <>
              <div className="mt-0.5 flex flex-wrap items-center gap-x-2 gap-y-1">
                <p className="font-friendly text-2xl leading-8 font-extrabold break-words tabular-nums">{value}</p>
                {chip ? (
                  <span className={`inline-flex h-6 max-w-full items-center rounded-full px-2.5 text-xs font-bold ${highlight ? "bg-surface/85" : "bg-secondary-container text-on-secondary-container"}`}>
                    {chip}
                  </span>
                ) : null}
              </div>
              {hint ? <p className={`mt-0.5 text-xs leading-4 ${highlight ? "text-on-primary-container" : "text-muted"}`}>{hint}</p> : null}
            </>
          )}
        </div>
      </div>
    </div>
  );
}

/**
 * Welcome banner at the top of a dashboard (TT-045 compact revision): text and actions on the left,
 * a small drawn learning-corner illustration on the right (decorative, from `md`).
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
  /** Optional content under the actions (e.g. a short summary). */
  aside?: ReactNode;
}) {
  return (
    <section className="relative mb-5 overflow-hidden rounded-2xl border border-border bg-surface-variant shadow-1">
      <div className="pointer-events-none absolute inset-y-0 right-0 hidden w-[300px] md:block lg:w-[340px]" aria-hidden="true">
        <HeroIllustration />
      </div>
      <div className="relative flex flex-col gap-4 p-5 sm:p-6 md:pr-[320px] lg:flex-row lg:items-center lg:justify-between lg:pr-[360px]">
        <div className="min-w-0">
          {eyebrow ? <p className="mb-1 text-xs font-bold tracking-[0.16em] text-muted uppercase">{eyebrow}</p> : null}
          <h1 className="font-friendly text-2xl leading-8 font-extrabold break-words">{title}</h1>
          {description ? <div className="mt-1 text-sm leading-5 text-on-surface-variant">{description}</div> : null}
          {aside ? <div className="mt-3 min-w-0">{aside}</div> : null}
        </div>
        {actions ? <div className="flex shrink-0 flex-wrap gap-2">{actions}</div> : null}
      </div>
    </section>
  );
}

/** Learning-corner scene for {@link HeroBanner}: theme fills only, no image asset. */
function HeroIllustration() {
  return (
    <svg className="h-full w-full" viewBox="0 96 460 150" preserveAspectRatio="xMidYMin slice">
      {/* curved panel */}
      <path d="M70 0H460V300H40C10 230 0 150 30 90C45 55 60 25 70 0Z" className="fill-secondary-container" />
      <circle cx="380" cy="70" r="46" className="fill-tertiary-container" opacity="0.8" />
      {/* window light */}
      <path d="M150 0H250L200 300H90Z" className="fill-surface" opacity="0.28" />
      {/* table */}
      <rect x="120" y="214" width="300" height="14" rx="7" className="fill-on-secondary-container" opacity="0.85" />
      <rect x="150" y="228" width="10" height="72" rx="4" className="fill-on-secondary-container" opacity="0.7" />
      <rect x="380" y="228" width="10" height="72" rx="4" className="fill-on-secondary-container" opacity="0.7" />
      {/* books */}
      <rect x="160" y="196" width="96" height="18" rx="4" className="fill-accent-decor" />
      <rect x="168" y="178" width="84" height="18" rx="4" className="fill-tertiary-container" />
      <rect x="156" y="160" width="90" height="18" rx="4" className="fill-primary" opacity="0.85" />
      <rect x="164" y="166" width="70" height="3" rx="1.5" className="fill-surface" opacity="0.7" />
      {/* apple */}
      <circle cx="206" cy="146" r="13" className="fill-accent" opacity="0.85" />
      <path d="M206 133c2-8 8-10 12-9-2 6-7 9-12 9Z" className="fill-primary" />
      {/* ABC blocks */}
      <rect x="282" y="178" width="36" height="36" rx="6" className="fill-surface" />
      <rect x="322" y="178" width="36" height="36" rx="6" className="fill-tertiary-container" />
      <rect x="302" y="142" width="36" height="36" rx="6" className="fill-primary-container" />
      <text x="300" y="203" textAnchor="middle" className="fill-primary font-friendly" fontSize="18" fontWeight="800">A</text>
      <text x="340" y="203" textAnchor="middle" className="fill-on-tertiary-container font-friendly" fontSize="18" fontWeight="800">B</text>
      <text x="320" y="167" textAnchor="middle" className="fill-accent font-friendly" fontSize="18" fontWeight="800">C</text>
      {/* plant */}
      <path d="M396 214h40l-6 -40h-28Z" className="fill-accent-decor" />
      <path d="M416 174C412 140 400 120 380 108" className="stroke-primary" strokeWidth="3" fill="none" strokeLinecap="round" />
      <path d="M416 174C420 140 432 118 448 104" className="stroke-primary" strokeWidth="3" fill="none" strokeLinecap="round" />
      <ellipse cx="386" cy="118" rx="14" ry="7" transform="rotate(35 386 118)" className="fill-primary" opacity="0.8" />
      <ellipse cx="404" cy="140" rx="14" ry="7" transform="rotate(-30 404 140)" className="fill-secondary" />
      <ellipse cx="440" cy="114" rx="14" ry="7" transform="rotate(-40 440 114)" className="fill-primary" opacity="0.8" />
      <ellipse cx="428" cy="142" rx="14" ry="7" transform="rotate(30 428 142)" className="fill-secondary" />
      {/* hanging leaves */}
      <path d="M110 0C112 30 122 52 138 70" className="stroke-secondary" strokeWidth="2.5" fill="none" strokeLinecap="round" />
      <ellipse cx="118" cy="30" rx="10" ry="5" transform="rotate(60 118 30)" className="fill-secondary" opacity="0.7" />
      <ellipse cx="130" cy="54" rx="10" ry="5" transform="rotate(-20 130 54)" className="fill-primary" opacity="0.6" />
    </svg>
  );
}

/** Section heading inside a page (h2) with an optional action on the right. */
export function SectionTitle({ id, children, action }: { id?: string; children: ReactNode; action?: ReactNode }) {
  return (
    <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
      <h2 id={id} className="font-friendly text-base leading-6 font-bold">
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
    <div role="tablist" aria-label={label} className="mb-4 flex gap-1 overflow-x-auto overflow-y-hidden shadow-[inset_0_-1px_0_var(--tt-color-border)] [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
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
            className={`h-control shrink-0 rounded-t-md border-b-2 px-4 text-sm font-semibold whitespace-nowrap transition-colors duration-(--tt-motion-fast) ${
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
