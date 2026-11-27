import { statusMeta, TONE_CLASSES, type StatusDomain, type Tone } from "@/lib/status";
import { Icon } from "./icon";

export function Badge({ tone = "neutral", icon, children }: { tone?: Tone; icon?: string; children: React.ReactNode }) {
  return (
    <span className={`inline-flex h-6 items-center gap-1 rounded-full px-2.5 text-xs font-semibold whitespace-nowrap ${TONE_CLASSES[tone]}`}>
      {icon ? <Icon name={icon} size={12} /> : <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-current" />}
      {children}
    </span>
  );
}

/** Text label is always present; color is never the only signal. */
export function StatusBadge({ domain, value }: { domain: StatusDomain; value: string | null | undefined }) {
  const m = statusMeta(domain, value);
  return (
    <Badge tone={m.tone} icon={m.icon}>
      {m.label}
    </Badge>
  );
}

export const SIMULATION_BADGE_TEXT = "Simulasi AI · Mode Demo";
export const SIMULATION_EXPLANATION = "Hasil ini adalah simulasi, bukan prediksi AI sungguhan.";

/** "Simulasi AI · Mode Demo" label (design-system §5). */
export function SimulationBadge() {
  return (
    <span
      className="inline-flex h-7 items-center gap-1.5 rounded-full border-[1.5px] border-dashed border-simulation-border bg-simulation-container px-3 text-xs font-semibold text-on-simulation"
      aria-label={`Simulasi AI, mode demo. ${SIMULATION_EXPLANATION}`}
      role="note"
    >
      <Icon name="science" size={14} />
      <span aria-hidden="true">{SIMULATION_BADGE_TEXT}</span>
    </span>
  );
}

export function SimulatedPayoutLabel() {
  return (
    <span className="inline-flex h-6 items-center gap-1 rounded-full border-[1.5px] border-dashed border-simulation-border bg-simulation-container px-2.5 text-xs font-semibold text-on-simulation">
      <Icon name="science" size={12} />
      Simulasi
    </span>
  );
}
