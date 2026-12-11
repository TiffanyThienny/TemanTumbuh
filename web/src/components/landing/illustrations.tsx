/**
 * Landing page drawings (human request 2026-12-09, reference designs): a family reading together, feature
 * icons, a cheering child, leaf sprigs, hills and two phone screens that show real app screens.
 * Token colours only (ADR 0016); every drawing is decorative and hidden from assistive tech.
 */

type Hair = "long" | "short" | "bangs";

/** A round face. [hair] picks the hairstyle; [eyes]/[mouth] pick the expression. Units scale with [r]. */
function Face({
  cx, cy, r, hair, eyes = "open", mouth = "smile", hairTone = "fill-on-accent-container",
}: {
  cx: number; cy: number; r: number; hair: Hair; eyes?: "open" | "happy"; mouth?: "smile" | "open"; hairTone?: string;
}) {
  const p = (dx: number, dy: number) => `${cx + dx * r} ${cy + dy * r}`;
  const brow = hairTone.replace("fill-", "stroke-");
  return (
    <g>
      {hair === "long" ? (
        <path
          d={`M${p(-1.05, -0.3)}C${p(-1.3, -1.45)} ${p(1.3, -1.45)} ${p(1.05, -0.3)}C${p(1.35, 0.6)} ${p(1.15, 1.4)} ${p(1.32, 1.9)}Q${p(0.9, 2.08)} ${p(0.55, 1.6)}L${p(-0.55, 1.6)}Q${p(-0.9, 2.08)} ${p(-1.32, 1.9)}C${p(-1.15, 1.4)} ${p(-1.35, 0.6)} ${p(-1.05, -0.3)}Z`}
          className={hairTone}
        />
      ) : null}
      {hair === "bangs" ? (
        <>
          <circle cx={cx - r * 1.08} cy={cy + r * 0.1} r={r * 0.42} className={hairTone} />
          <circle cx={cx + r * 1.08} cy={cy + r * 0.1} r={r * 0.42} className={hairTone} />
          <circle cx={cx - r * 0.82} cy={cy - r * 0.2} r={r * 0.12} className="fill-accent-decor" />
          <circle cx={cx + r * 0.82} cy={cy - r * 0.2} r={r * 0.12} className="fill-accent-decor" />
        </>
      ) : null}
      <rect x={cx - r * 0.26} y={cy + r * 0.7} width={r * 0.52} height={r * 0.6} rx={r * 0.1} className="fill-accent-container" />
      {hair !== "long" ? (
        <>
          <circle cx={cx - r * 0.98} cy={cy + r * 0.14} r={r * 0.17} className="fill-accent-container" />
          <circle cx={cx + r * 0.98} cy={cy + r * 0.14} r={r * 0.17} className="fill-accent-container" />
        </>
      ) : null}
      <circle cx={cx} cy={cy} r={r} className="fill-accent-container" />
      {hair === "short" ? (
        <path
          d={`M${p(-1.0, 0.1)}C${p(-1.2, -1.5)} ${p(0.95, -1.62)} ${p(1.02, -0.05)}C${p(0.95, -0.35)} ${p(0.75, -0.5)} ${p(0.55, -0.5)}C${p(0.2, -0.25)} ${p(-0.4, -0.55)} ${p(-0.62, -0.4)}C${p(-0.8, -0.3)} ${p(-0.9, -0.1)} ${p(-1.0, 0.1)}Z`}
          className={hairTone}
        />
      ) : null}
      {hair === "long" ? (
        <path
          d={`M${p(-1.04, 0.25)}C${p(-1.2, -1.58)} ${p(1.2, -1.58)} ${p(1.04, 0.25)}C${p(0.85, -0.3)} ${p(0.45, -0.55)} ${p(0.05, -0.6)}C${p(-0.35, -0.35)} ${p(-0.75, -0.15)} ${p(-1.0, 0.25)}Z`}
          className={hairTone}
        />
      ) : null}
      {hair === "bangs" ? (
        <path
          d={`M${p(-1.02, 0.05)}C${p(-1.14, -1.5)} ${p(1.14, -1.5)} ${p(1.02, 0.05)}C${p(0.9, -0.25)} ${p(0.8, -0.3)} ${p(0.6, -0.28)}Q${p(0.4, -0.42)} ${p(0.2, -0.3)}Q${p(0, -0.44)} ${p(-0.2, -0.3)}Q${p(-0.4, -0.42)} ${p(-0.6, -0.28)}C${p(-0.8, -0.3)} ${p(-0.9, -0.25)} ${p(-1.0, 0.05)}Z`}
          className={hairTone}
        />
      ) : null}
      {hair !== "bangs" ? (
        <g className={brow} strokeWidth={r * 0.06} fill="none" strokeLinecap="round">
          <path d={`M${p(-0.5, -0.12)}Q${p(-0.36, -0.2)} ${p(-0.22, -0.12)}`} />
          <path d={`M${p(0.22, -0.12)}Q${p(0.36, -0.2)} ${p(0.5, -0.12)}`} />
        </g>
      ) : null}
      {eyes === "open" ? (
        <>
          {[-1, 1].map((s) => (
            <g key={s}>
              <ellipse cx={cx + s * r * 0.36} cy={cy + r * 0.1} rx={r * 0.085} ry={r * 0.12} className="fill-on-surface" />
              <circle cx={cx + s * r * 0.36 + r * 0.03} cy={cy + r * 0.06} r={r * 0.03} className="fill-surface" />
            </g>
          ))}
        </>
      ) : (
        <g className="stroke-on-surface" strokeWidth={r * 0.07} fill="none" strokeLinecap="round">
          <path d={`M${p(-0.5, 0.14)}Q${p(-0.36, -0.02)} ${p(-0.22, 0.14)}`} />
          <path d={`M${p(0.22, 0.14)}Q${p(0.36, -0.02)} ${p(0.5, 0.14)}`} />
        </g>
      )}
      <path d={`M${p(-0.05, 0.28)}Q${p(0, 0.34)} ${p(0.05, 0.28)}`} className="stroke-accent-decor" strokeWidth={r * 0.05} fill="none" strokeLinecap="round" />
      <circle cx={cx - r * 0.62} cy={cy + r * 0.36} r={r * 0.15} className="fill-accent-decor" opacity="0.5" />
      <circle cx={cx + r * 0.62} cy={cy + r * 0.36} r={r * 0.15} className="fill-accent-decor" opacity="0.5" />
      {mouth === "open" ? (
        <>
          <path d={`M${p(-0.24, 0.42)}Q${p(0, 0.84)} ${p(0.24, 0.42)}Z`} className="fill-on-accent-container" />
          <ellipse cx={cx} cy={cy + r * 0.6} rx={r * 0.1} ry={r * 0.05} className="fill-accent-decor" />
        </>
      ) : (
        <path d={`M${p(-0.24, 0.44)}Q${p(0, 0.7)} ${p(0.24, 0.44)}`} className="stroke-on-surface" strokeWidth={r * 0.07} fill="none" strokeLinecap="round" />
      )}
    </g>
  );
}

function Leaf({ x, y, rot, size = 1, tone = "fill-primary" }: { x: number; y: number; rot: number; size?: number; tone?: string }) {
  return (
    <path
      d={`M${x} ${y}c${8 * size} ${-10 * size} ${24 * size} ${-10 * size} ${32 * size} 0c${-8 * size} ${10 * size} ${-24 * size} ${10 * size} ${-32 * size} 0z`}
      transform={`rotate(${rot} ${x} ${y})`}
      className={tone}
    />
  );
}

/** A leafy sprig for section corners. */
export function LeafSprig({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="0 0 120 200" className={className} aria-hidden="true" focusable="false">
      <path d="M60 200C58 150 64 90 86 20" className="stroke-primary" strokeWidth="4" fill="none" strokeLinecap="round" opacity="0.7" />
      <Leaf x={60} y={170} rot={-150} size={1.5} tone="fill-secondary" />
      <Leaf x={61} y={140} rot={-30} size={1.4} tone="fill-primary" />
      <Leaf x={66} y={105} rot={-155} size={1.3} tone="fill-primary-container" />
      <Leaf x={72} y={75} rot={-35} size={1.2} tone="fill-secondary" />
      <Leaf x={80} y={45} rot={-140} size={1} tone="fill-primary" />
    </svg>
  );
}

/** Soft rolling hills, full width, for the bottom of the page. */
export function Hills({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="0 0 1440 120" preserveAspectRatio="none" className={className} aria-hidden="true" focusable="false">
      <path d="M0 70C220 20 420 30 640 70S1100 110 1440 50V120H0Z" className="fill-secondary-container" />
      <path d="M0 100C300 70 520 80 800 100S1240 120 1440 90V120H0Z" className="fill-primary-container" />
    </svg>
  );
}

const BACKDROP = "M88 150C110 60 232 18 342 28C470 40 584 70 592 200C600 330 562 432 420 452C270 470 118 452 68 362C38 300 68 230 88 150Z";

/** Hero: mother, father and a child reading an open book, in front of a house, sun and bushes. */
export function FamilyScene({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="0 0 600 480" className={`h-auto w-full ${className}`} aria-hidden="true" focusable="false">
      <defs>
        <clipPath id="tt-family-back">
          <path d={BACKDROP} />
        </clipPath>
      </defs>
      <path d={BACKDROP} className="fill-secondary-container" opacity="0.8" />
      <circle cx="510" cy="96" r="46" className="fill-tertiary-container" opacity="0.85" />
      <g className="fill-surface" opacity="0.9">
        <ellipse cx="150" cy="96" rx="40" ry="16" />
        <ellipse cx="178" cy="84" rx="28" ry="18" />
      </g>
      <g clipPath="url(#tt-family-back)">
        {/* house */}
        <g opacity="0.6">
          <rect x="478" y="196" width="104" height="150" rx="6" className="fill-surface" />
          <path d="M464 204L530 146L596 204Z" className="fill-surface" />
          {[214, 252].map((y) =>
            [494, 540].map((x) => <rect key={`${x}-${y}`} x={x} y={y} width="26" height="26" rx="4" className="fill-primary-container" />),
          )}
        </g>
        {/* bushes */}
        <g>
          <circle cx="92" cy="380" r="46" className="fill-secondary" opacity="0.35" />
          <circle cx="140" cy="400" r="40" className="fill-primary" opacity="0.3" />
          <circle cx="540" cy="390" r="50" className="fill-secondary" opacity="0.35" />
          <circle cx="580" cy="360" r="36" className="fill-primary" opacity="0.3" />
        </g>
        <path d="M40 420C80 380 120 370 150 300" className="stroke-primary" strokeWidth="4" fill="none" strokeLinecap="round" />
        <Leaf x={120} y={360} rot={-60} size={1.6} />
        <Leaf x={136} y={330} rot={-120} size={1.4} tone="fill-secondary" />
        <Leaf x={100} y={390} rot={-150} size={1.4} tone="fill-secondary" />
        <path d="M0 420Q300 380 600 420V480H0Z" className="fill-primary-container" />
      </g>

      {/* father (back right) */}
      <path d="M318 480C316 330 350 264 422 258C496 264 530 330 530 480Z" className="fill-secondary" />
      <path d="M404 262L422 288L440 262Z" className="fill-accent-container" />
      <Face cx={422} cy={168} r={58} hair="short" hairTone="fill-on-tertiary-container" />
      {/* mother (left) */}
      <path d="M96 480C96 350 132 294 206 290C278 294 310 350 310 480Z" className="fill-surface stroke-border" strokeWidth="2" />
      <Face cx={206} cy={192} r={56} hair="long" />
      {/* child (front) */}
      <path d="M246 480C246 384 270 334 320 330C370 334 394 384 394 480Z" className="fill-tertiary-container" />
      <path d="M306 334Q320 346 334 334" className="stroke-tertiary" strokeWidth="3" fill="none" strokeLinecap="round" />
      <Face cx={320} cy={272} r={50} hair="bangs" eyes="happy" mouth="open" />
      {/* open book */}
      <path d="M244 370L320 386V456L244 440Z" className="fill-primary" />
      <path d="M320 386L396 370V440L320 456Z" className="fill-primary" />
      <path d="M250 364L320 379V448L250 433Z" className="fill-surface" />
      <path d="M320 379L390 364V433L320 448Z" className="fill-surface" />
      <path d="M320 379V448" className="stroke-border-strong" strokeWidth="1.5" opacity="0.6" />
      <g className="stroke-border-strong" strokeWidth="4" strokeLinecap="round" opacity="0.45">
        <path d="M262 384L306 393" />
        <path d="M262 398L300 406" />
        <path d="M262 412L304 421" />
      </g>
      <path d="M332 430Q356 420 380 426" className="stroke-primary-container" strokeWidth="6" fill="none" strokeLinecap="round" />
      <rect x="352" y="400" width="5" height="22" rx="2" className="fill-on-accent-container" />
      <circle cx="354" cy="396" r="15" className="fill-secondary" />
      <circle cx="346" cy="388" r="6" className="fill-primary-container" opacity="0.6" />
      {/* hands */}
      <circle cx="250" cy="420" r="12" className="fill-accent-container" />
      <circle cx="396" cy="420" r="12" className="fill-accent-container" />

      <path d="M0 462Q160 440 300 452T600 446V480H0Z" className="fill-background" />
      {/* heart and sparkles */}
      <path d="M316 70c-9-16-34-12-32 9 2 16 32 34 32 34s30-18 32-34c2-21-23-25-32-9z" className="fill-accent-decor" />
      <path d="M560 250l4 9 9 4-9 4-4 9-4-9-9-4 9-4z" className="fill-tertiary-container" />
      <path d="M60 200l3 7 7 3-7 3-3 7-3-7-7-3 7-3z" className="fill-tertiary-container" />
    </svg>
  );
}

/** A happy child with a fist up, for the closing banner. */
export function KidCheer({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="0 0 200 210" className={className} aria-hidden="true" focusable="false">
      <path d="M48 210Q48 132 100 126Q152 132 152 210Z" className="fill-tertiary-container" />
      <path d="M100 154l5 10 11 2-8 8 2 11-10-5-10 5 2-11-8-8 11-2z" className="fill-surface" opacity="0.9" />
      <path d="M140 140Q166 112 162 80" className="stroke-tertiary-container" strokeWidth="18" fill="none" strokeLinecap="round" />
      <circle cx="162" cy="72" r="13" className="fill-accent-container" />
      <Face cx={98} cy={84} r={42} hair="short" eyes="happy" mouth="open" />
      <g className="stroke-tertiary-container" strokeWidth="5" strokeLinecap="round">
        <path d="M182 50l10-10" />
        <path d="M186 72h12" />
        <path d="M172 32l4-14" />
      </g>
    </svg>
  );
}

/** Small feature art in a 64×64 box. */
export function FeatureArt({ kind, size = 64 }: { kind: "learn" | "magic" | "shop" | "progress" | "consult"; size?: number }) {
  return (
    <svg viewBox="0 0 64 64" width={size} height={size} aria-hidden="true" focusable="false">
      {kind === "learn" ? (
        <>
          <rect x="6" y="30" width="24" height="24" rx="5" className="fill-tertiary-container" />
          <rect x="34" y="30" width="24" height="24" rx="5" className="fill-info-container" />
          <rect x="20" y="6" width="24" height="24" rx="5" className="fill-accent-container" />
          <text x="18" y="48" textAnchor="middle" fontSize="15" fontWeight="800" className="fill-on-tertiary-container">A</text>
          <text x="46" y="48" textAnchor="middle" fontSize="15" fontWeight="800" className="fill-on-info-container">B</text>
          <text x="32" y="24" textAnchor="middle" fontSize="15" fontWeight="800" className="fill-accent">1</text>
        </>
      ) : null}
      {kind === "magic" ? (
        <>
          <rect x="6" y="18" width="46" height="34" rx="8" className="fill-info" />
          <rect x="20" y="12" width="16" height="10" rx="3" className="fill-info" />
          <circle cx="29" cy="35" r="11" className="fill-surface" />
          <circle cx="29" cy="35" r="6" className="fill-info-container" />
          <path d="M52 4l3 7 7 3-7 3-3 7-3-7-7-3 7-3z" className="fill-tertiary-container" />
        </>
      ) : null}
      {kind === "shop" ? (
        <>
          <rect x="10" y="26" width="44" height="30" rx="4" className="fill-surface" />
          <rect x="10" y="26" width="44" height="30" rx="4" className="stroke-border-strong" strokeWidth="2" fill="none" />
          <path d="M6 14h52l-4 14H10z" className="fill-accent-decor" />
          <path d="M19 14h9l-2 14h-9zM37 14h9l2 14h-9z" className="fill-surface" opacity="0.8" />
          <path d="M32 34l3 6 6 1-4.5 4.5 1 6.5-5.5-3-5.5 3 1-6.5L23 41l6-1z" className="fill-tertiary-container" />
        </>
      ) : null}
      {kind === "progress" ? (
        <>
          <rect x="8" y="38" width="12" height="18" rx="3" className="fill-primary" />
          <rect x="26" y="28" width="12" height="28" rx="3" className="fill-tertiary-container" />
          <rect x="44" y="18" width="12" height="38" rx="3" className="fill-primary" />
          <path d="M8 30L26 18L38 22L56 6" className="stroke-accent-decor" strokeWidth="4" fill="none" strokeLinecap="round" strokeLinejoin="round" />
          <path d="M48 6h8v8" className="stroke-accent-decor" strokeWidth="4" fill="none" strokeLinecap="round" strokeLinejoin="round" />
        </>
      ) : null}
      {kind === "consult" ? (
        <>
          <path d="M8 60Q8 40 26 38Q44 40 44 60Z" className="fill-primary" />
          <circle cx="26" cy="26" r="12" className="fill-accent-container" />
          <path d="M14 26C14 12 38 12 38 26C34 20 22 18 14 26Z" className="fill-on-accent-container" />
          <rect x="38" y="6" width="22" height="16" rx="6" className="fill-info-container" />
          <circle cx="44" cy="14" r="2" className="fill-on-info-container" />
          <circle cx="49" cy="14" r="2" className="fill-on-info-container" />
          <circle cx="54" cy="14" r="2" className="fill-on-info-container" />
        </>
      ) : null}
    </svg>
  );
}

function Phone({ children, className = "" }: { children: React.ReactNode; className?: string }) {
  return (
    <div className={`w-[210px] shrink-0 rounded-[34px] border-[7px] border-on-surface bg-background p-3 pt-6 shadow-2 ${className}`}>
      <div className="mx-auto -mt-4 mb-3 h-2 w-16 rounded-full bg-on-surface" />
      {children}
    </div>
  );
}

const DAYS = ["S", "S", "R", "K", "J", "S", "M"];

/** Two phones with the real app screens: home with categories, and the weekly learning tracker. */
export function PhonePreview() {
  return (
    <div className="relative flex origin-top scale-[0.82] justify-center max-sm:-mb-16 sm:scale-100" aria-hidden="true">
      <Phone className="relative z-10 -rotate-3">
        <p className="font-friendly text-base font-extrabold">Halo, Bunda!</p>
        <p className="text-[10px] leading-3 text-muted">Mau belajar apa hari ini?</p>
        <div className="mt-3 rounded-xl bg-surface p-2.5 shadow-1">
          <p className="text-[10px] font-bold">Lanjutkan belajar</p>
          <p className="text-[10px] text-muted">Mengenal Angka</p>
          <div className="mt-1.5 flex items-center gap-2">
            <span className="h-1.5 flex-1 rounded-full bg-surface-variant">
              <span className="block h-full w-3/5 rounded-full bg-primary" />
            </span>
            <span className="flex size-5 items-center justify-center rounded-full bg-primary text-[8px] text-on-primary">▶</span>
          </div>
        </div>
        <p className="mt-3 text-[10px] font-bold">Kategori belajar</p>
        <div className="mt-1.5 grid grid-cols-2 gap-1.5">
          {[
            ["123", "Angka", "bg-tertiary-container text-on-tertiary-container"],
            ["ABC", "Huruf", "bg-info-container text-on-info-container"],
            ["Aa", "Kosakata", "bg-accent-container text-on-accent-container"],
            ["◆", "Benda", "bg-primary-container text-on-primary-container"],
          ].map(([big, label, tone]) => (
            <span key={label} className={`flex flex-col items-center rounded-lg py-2 ${tone}`}>
              <span className="font-friendly text-sm font-extrabold">{big}</span>
              <span className="text-[9px] font-semibold">{label}</span>
            </span>
          ))}
        </div>
      </Phone>
      <Phone className="-ml-3 mt-10 rotate-3">
        <p className="font-friendly text-sm font-extrabold">Belajar minggu ini</p>
        <div className="mt-2 rounded-xl bg-secondary-container p-2.5">
          <div className="flex justify-between">
            {DAYS.map((d, i) => (
              <span key={i} className="flex flex-col items-center gap-0.5">
                <span className={`flex size-4 items-center justify-center rounded-full text-[7px] ${i < 4 ? "bg-primary text-on-primary" : "bg-surface"}`}>{i < 4 ? "✓" : ""}</span>
                <span className="text-[7px] font-semibold">{d}</span>
              </span>
            ))}
          </div>
          <p className="mt-2 text-[9px] font-bold text-on-secondary-container">4 hari belajar minggu ini</p>
        </div>
        <div className="mt-3 rounded-xl bg-surface p-2.5 shadow-1">
          <p className="text-[10px] font-bold">Hebat!</p>
          <p className="text-[9px] text-muted">Si kecil menebak 5 benda hari ini.</p>
          <div className="mt-1.5 flex gap-0.5 text-[10px] text-tertiary">★★★</div>
        </div>
        <div className="mt-3 h-7 rounded-full bg-primary" />
      </Phone>
    </div>
  );
}
