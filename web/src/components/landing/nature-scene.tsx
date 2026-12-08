/**
 * Shared Warm Nature scene (TT-040) for the landing page and the login/register pages: sun, clouds, hills,
 * sprouts and "Tumbu", the round guide character of the app, with a parent figure. Token colours only (ADR 0016);
 * decorative, hidden from assistive tech.
 */
export function NatureScene({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="0 0 480 360" className={`h-auto w-full ${className}`} aria-hidden="true" focusable="false">
      {/* sky decorations */}
      <circle cx="392" cy="70" r="42" className="fill-tertiary-container" />
      <g className="fill-surface">
        <circle cx="74" cy="84" r="18" />
        <circle cx="100" cy="74" r="24" />
        <circle cx="126" cy="86" r="17" />
        <rect x="74" y="84" width="52" height="18" />
        <circle cx="282" cy="118" r="13" />
        <circle cx="300" cy="110" r="18" />
        <circle cx="318" cy="120" r="12" />
        <rect x="282" y="118" width="36" height="14" />
      </g>
      {/* hills */}
      <path d="M0 270 Q120 214 250 262 T480 248 V360 H0Z" className="fill-primary-container" />
      <path d="M0 312 Q200 268 480 306 V360 H0Z" className="fill-secondary-container" />
      {/* sprouts */}
      <g className="stroke-primary" strokeWidth="3" strokeLinecap="round" fill="none">
        <path d="M54 300 q4 -18 0 -34" />
        <path d="M430 296 q-4 -16 0 -30" />
      </g>
      <path d="M54 282 q14 -14 22 -4 q-10 8 -22 4z" className="fill-primary" />
      <path d="M54 274 q-14 -12 -20 -2 q8 8 20 2z" className="fill-secondary" />
      <path d="M430 280 q12 -12 20 -2 q-9 7 -20 2z" className="fill-primary" />
      {/* parent */}
      <g>
        <circle cx="196" cy="168" r="22" className="fill-accent-container" />
        <path d="M196 146 q-24 2 -22 24 q10 -14 22 -14 q12 0 22 14 q2 -22 -22 -24z" className="fill-on-surface" />
        <path d="M168 288 q-4 -72 28 -92 q32 20 28 92z" className="fill-primary" />
        <path d="M206 214 q30 10 52 34" className="stroke-primary" strokeWidth="12" strokeLinecap="round" fill="none" />
      </g>
      {/* Tumbu */}
      <g>
        <circle cx="290" cy="222" r="28" className="fill-tertiary-container" />
        <circle cx="281" cy="218" r="3.5" className="fill-on-surface" />
        <circle cx="299" cy="218" r="3.5" className="fill-on-surface" />
        <path d="M282 230 q8 7 16 0" className="stroke-on-surface" strokeWidth="3" strokeLinecap="round" fill="none" />
        <circle cx="273" cy="228" r="4" className="fill-accent-decor" />
        <circle cx="307" cy="228" r="4" className="fill-accent-decor" />
        <path d="M290 194 q-2 -12 6 -18" className="stroke-primary" strokeWidth="3" strokeLinecap="round" fill="none" />
        <path d="M296 176 q10 -6 14 2 q-8 6 -14 -2z" className="fill-primary" />
        <path d="M270 288 q-2 -32 20 -38 q22 6 20 38z" className="fill-secondary" />
        <path d="M268 262 l-18 -16 M312 262 l18 -18" className="stroke-secondary" strokeWidth="9" strokeLinecap="round" />
      </g>
      {/* little stars of joy */}
      <g className="fill-accent-decor">
        <circle cx="340" cy="186" r="5" />
        <circle cx="246" cy="150" r="4" />
        <circle cx="150" cy="130" r="3" />
      </g>
    </svg>
  );
}
