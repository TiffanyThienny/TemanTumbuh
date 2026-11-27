import { BrandMark } from "@/components/ui/brand";

/** Decorative Warm Nature illustration (token colours only, hidden from assistive tech). */
function NatureIllustration() {
  return (
    <svg viewBox="0 0 320 220" className="h-auto w-full max-w-sm" aria-hidden="true" focusable="false">
      <circle cx="250" cy="58" r="34" className="fill-tertiary-container" />
      <ellipse cx="160" cy="200" rx="160" ry="34" className="fill-secondary-container" />
      <path d="M40 200c10-60 50-96 96-104-8 44-40 86-96 104z" className="fill-primary" />
      <path d="M136 96c-30 30-62 66-96 104" className="stroke-on-primary-container" strokeWidth="3" fill="none" strokeLinecap="round" />
      <path d="M150 200c4-46 30-78 68-88-2 38-26 72-68 88z" className="fill-secondary" />
      <circle cx="232" cy="176" r="18" className="fill-accent-decor" />
      <circle cx="270" cy="186" r="11" className="fill-accent-decor" />
      <circle cx="92" cy="60" r="8" className="fill-accent-decor" />
      <circle cx="60" cy="96" r="5" className="fill-tertiary-container" />
    </svg>
  );
}

export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]">
      <aside className="relative hidden flex-col justify-between overflow-hidden bg-primary-container p-10 text-on-primary-container lg:flex xl:p-12">
        <BrandMark />
        <div className="flex flex-col gap-8">
          <NatureIllustration />
          <div>
            <p className="font-friendly text-4xl leading-[44px] font-bold text-balance">Tumbuh bersama, belajar dengan gembira.</p>
            <p className="mt-4 max-w-md text-base leading-6">
              Dasbor untuk guru dan admin TemanTumbuh: kelola materi, konsultasi, dan platform dengan tenang dan rapi.
            </p>
          </div>
        </div>
        <p className="text-sm">© TemanTumbuh</p>
      </aside>
      <div className="flex min-w-0 flex-col">
        <header className="flex h-header items-center px-4 sm:px-6 lg:hidden">
          <BrandMark />
        </header>
        <main id="main" className="flex flex-1 items-start justify-center px-4 pt-2 pb-10 sm:px-6 sm:pt-6 lg:items-center lg:p-10">
          <div className="w-full min-w-0 max-w-[480px]">{children}</div>
        </main>
      </div>
    </div>
  );
}
