import Image from "next/image";

/** The puzzle mascots mark: a sage and a mustard puzzle piece with smiles (TT-045 rev 9). Decorative. */
export function PuzzleMark({ height = 32, className = "" }: { height?: number; className?: string }) {
  // Source is 1171×560 (docs/design/brand/temantumbuh-logo.png, cropped to the mascots).
  const width = Math.round((height * 1171) / 560);
  return (
    <Image
      src="/brand/tt-logo-mark.png"
      alt=""
      aria-hidden="true"
      width={width}
      height={height}
      style={{ width, height }}
      className={`shrink-0 ${className}`}
      priority
    />
  );
}

/** TemanTumbuh wordmark with the puzzle mascots mark (the name is the accessible text). */
export function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span className="inline-flex items-center gap-1.5 text-on-surface">
      <PuzzleMark height={compact ? 26 : 32} />
      <span className={compact ? "sr-only" : "font-friendly text-xl leading-6 font-extrabold tracking-tight"}>
        Teman<span className="text-primary">Tumbuh</span>
      </span>
    </span>
  );
}
