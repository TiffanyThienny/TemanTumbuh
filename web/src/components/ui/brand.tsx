/** TemanTumbuh wordmark with a leaf mark (decorative mark; the name is the accessible text). */
export function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span className="inline-flex items-center gap-2 text-on-surface">
      <span className="flex size-9 shrink-0 items-center justify-center rounded-full bg-primary text-on-primary" aria-hidden="true">
        <svg viewBox="0 0 24 24" width={20} height={20} fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
          <path d="M5 19c0-8 5-14 15-14 0 10-6 15-14 15M5 19l8-8" />
        </svg>
      </span>
      <span className={compact ? "sr-only" : "font-friendly text-lg leading-6 font-bold"}>TemanTumbuh</span>
    </span>
  );
}
