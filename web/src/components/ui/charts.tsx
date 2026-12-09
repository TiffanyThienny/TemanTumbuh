"use client";

import { formatNumber } from "@/lib/format";

/**
 * Small SVG charts for the dashboards (TT-045). No chart library: theme fills only. Every chart has a
 * text equivalent (aria-label on the figure plus a visible legend or value labels), so colour is never
 * the only carrier of the numbers. Values come straight from the API; nothing is estimated here.
 */

export interface ChartPoint {
  label: string;
  value: number;
}

/** Fill classes for categorical slices/bars, in order (sage, mustard, terracotta, blue, stone, deep sage). */
export const SERIES_FILLS = ["fill-primary", "fill-tertiary-container", "fill-accent-decor", "fill-info", "fill-border-strong", "fill-secondary"];
const SERIES_BG = ["bg-primary", "bg-tertiary-container", "bg-accent-decor", "bg-info", "bg-border-strong", "bg-secondary"];
const SERIES_STROKES = ["stroke-primary", "stroke-tertiary-container", "stroke-accent-decor", "stroke-info", "stroke-border-strong", "stroke-secondary"];

function niceMax(v: number) {
  if (v <= 0) return 1;
  const p = Math.pow(10, Math.floor(Math.log10(v)));
  const n = v / p;
  const step = n <= 1 ? 1 : n <= 2 ? 2 : n <= 5 ? 5 : 10;
  return step * p;
}

/**
 * Horizontal bar list for a light card: one row per item (label, bar, value), so it stays compact
 * whatever the number of items. The largest bar uses the primary colour.
 */
export function BarChart({ data, label, format = formatNumber }: { data: ChartPoint[]; label: string; format?: (n: number) => string }) {
  const top = Math.max(0, ...data.map((d) => d.value));
  return (
    <figure className="m-0" role="img" aria-label={`${label}: ${data.map((d) => `${d.label} ${format(d.value)}`).join(", ")}`}>
      <ul className="space-y-3" aria-hidden="true">
        {data.map((d) => (
          <li key={d.label} className="grid grid-cols-[minmax(0,8rem)_minmax(0,1fr)_auto] items-center gap-3 text-sm">
            <span className="truncate text-on-surface-variant">{d.label}</span>
            <span className="h-2.5 overflow-hidden rounded-full bg-surface-variant">
              <span
                className={`block h-full rounded-full ${d.value === top && top > 0 ? "bg-primary" : "bg-secondary-container"}`}
                style={{ width: `${top > 0 ? Math.max(2, (d.value / top) * 100) : 0}%` }}
              />
            </span>
            <span className="min-w-8 text-right font-semibold tabular-nums">{format(d.value)}</span>
          </li>
        ))}
      </ul>
    </figure>
  );
}

/**
 * Area/line chart (e.g. earnings per month) for a light card: wide and short so it stays compact.
 * Points are labelled underneath; the last point's value is shown as a tag.
 */
export function AreaChart({ data, label, format = formatNumber }: { data: ChartPoint[]; label: string; format?: (n: number) => string }) {
  const W = 640;
  const H = 180;
  const padX = 28;
  const padT = 34;
  const padB = 30;
  const max = niceMax(Math.max(0, ...data.map((d) => d.value)));
  const x = (i: number) => padX + ((W - padX * 2) * i) / Math.max(1, data.length - 1);
  const y = (v: number) => padT + (H - padT - padB) * (1 - v / max);
  const line = data.map((d, i) => `${i ? "L" : "M"}${x(i).toFixed(1)} ${y(d.value).toFixed(1)}`).join(" ");
  const area = `${line} L${x(data.length - 1)} ${y(0)} L${x(0)} ${y(0)} Z`;
  const last = data[data.length - 1];
  const tagX = Math.min(W - 112, Math.max(0, x(data.length - 1) - 104));
  const tagY = Math.max(2, y(last?.value ?? 0) - 30);
  return (
    <figure className="m-0">
      <svg viewBox={`0 0 ${W} ${H}`} className="h-auto max-h-56 w-full" role="img" aria-label={`${label}: ${data.map((d) => `${d.label} ${format(d.value)}`).join(", ")}`}>
        {[0, 0.5, 1].map((f) => (
          <line key={f} x1={padX} x2={W - padX} y1={y(max * f)} y2={y(max * f)} className="stroke-border" strokeDasharray="4 6" />
        ))}
        {data.length > 1 ? (
          <>
            <path d={area} className="fill-primary-container" opacity="0.7" />
            <path d={line} className="stroke-primary" strokeWidth="2.5" fill="none" strokeLinejoin="round" strokeLinecap="round" />
          </>
        ) : null}
        {data.map((d, i) => (
          <g key={d.label}>
            <circle cx={x(i)} cy={y(d.value)} r={i === data.length - 1 ? 5 : 3.5} className={i === data.length - 1 ? "fill-surface stroke-primary" : "fill-primary"} strokeWidth="2.5" />
            <text x={x(i)} y={H - 8} textAnchor="middle" fontSize="12" className="fill-muted">
              {d.label}
            </text>
          </g>
        ))}
        {last ? (
          <g>
            <rect x={tagX} y={tagY} width="100" height="22" rx="7" className="fill-primary" />
            <text x={tagX + 50} y={tagY + 15} textAnchor="middle" fontSize="12" fontWeight="700" className="fill-on-primary">
              {format(last.value)}
            </text>
          </g>
        ) : null}
      </svg>
    </figure>
  );
}

/** Donut chart with a centre label and a legend that lists every slice with its count and share. */
export function DonutChart({ data, label, centerLabel, format = formatNumber }: { data: ChartPoint[]; label: string; centerLabel: string; format?: (n: number) => string }) {
  const total = data.reduce((a, d) => a + d.value, 0);
  const R = 52;
  const C = 2 * Math.PI * R;
  let offset = 0;
  return (
    <div className="flex flex-col items-center gap-5 sm:flex-row sm:items-center">
      <svg viewBox="0 0 140 140" className="size-28 shrink-0" role="img" aria-label={`${label}: ${data.map((d) => `${d.label} ${format(d.value)}`).join(", ")}`}>
        <circle cx="70" cy="70" r={R} className="stroke-surface-variant" strokeWidth="20" fill="none" />
        {total > 0
          ? data.map((d, i) => {
              const len = (d.value / total) * C;
              const el = (
                <circle
                  key={d.label}
                  cx="70"
                  cy="70"
                  r={R}
                  fill="none"
                  strokeWidth="20"
                  className={SERIES_STROKES[i % SERIES_STROKES.length]}
                  strokeDasharray={`${Math.max(0, len - 1.5)} ${C}`}
                  strokeDashoffset={-offset}
                  transform="rotate(-90 70 70)"
                />
              );
              offset += len;
              return el;
            })
          : null}
        <text x="70" y="66" textAnchor="middle" fontSize="20" fontWeight="800" className="fill-on-surface font-friendly">
          {format(total)}
        </text>
        <text x="70" y="84" textAnchor="middle" fontSize="10" className="fill-muted">
          {centerLabel}
        </text>
      </svg>
      <ul className="w-full min-w-0 space-y-2 text-sm">
        {data.map((d, i) => (
          <li key={d.label} className="flex items-center gap-2.5">
            <span className={`size-3 shrink-0 rounded-full ${SERIES_BG[i % SERIES_BG.length]}`} aria-hidden="true" />
            <span className="min-w-0 flex-1 truncate">{d.label}</span>
            <span className="font-semibold tabular-nums">{format(d.value)}</span>
            <span className="w-10 text-right text-xs text-muted tabular-nums">{total ? Math.round((d.value / total) * 100) : 0}%</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
