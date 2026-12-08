import Link from "next/link";
import { BrandMark } from "@/components/ui/brand";
import { NatureScene } from "@/components/landing/nature-scene";

const POINTS = [
  "Kelola materi, jadwal konsultasi dan pendapatan di satu tempat.",
  "Orang tua membeli dan membayar lewat aplikasi; status dibayar selalu dari server.",
  "Tampilan dan warna sama dengan aplikasi orang tua.",
];

/** Login, register and password reset share the landing page look (TT-040, Warm Nature, ADR 0016). */
export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,6fr)_minmax(0,7fr)]">
      <aside className="relative hidden flex-col overflow-hidden bg-linear-to-b from-secondary-container to-primary-container p-10 text-on-secondary-container lg:flex xl:p-12">
        <Link href="/" className="self-start rounded-md" aria-label="TemanTumbuh, kembali ke beranda">
          <BrandMark />
        </Link>
        <div className="my-auto flex flex-col gap-6 py-8">
          <NatureScene className="max-w-md" />
          <div>
            <p className="font-friendly text-4xl leading-[44px] font-extrabold text-balance">Tumbuh bersama, belajar dengan gembira.</p>
            <ul className="mt-5 flex max-w-md flex-col gap-3 text-base leading-6">
              {POINTS.map((p) => (
                <li key={p} className="flex gap-3">
                  <span className="mt-2 size-2 shrink-0 rounded-full bg-primary" aria-hidden="true" />
                  <span>{p}</span>
                </li>
              ))}
            </ul>
          </div>
        </div>
        <p className="text-sm">© TemanTumbuh</p>
      </aside>
      <div className="flex min-w-0 flex-col bg-background">
        <header className="flex h-header items-center justify-between gap-4 px-4 sm:px-6">
          <Link href="/" className="rounded-md lg:invisible" aria-label="TemanTumbuh, beranda">
            <BrandMark />
          </Link>
          <Link href="/" className="tt-link text-sm font-medium">
            ← Kembali ke beranda
          </Link>
        </header>
        <main id="main" className="flex flex-1 items-start justify-center px-4 pt-2 pb-10 sm:px-6 sm:pt-6 lg:items-center lg:p-10">
          <div className="w-full min-w-0 max-w-[480px]">{children}</div>
        </main>
      </div>
    </div>
  );
}
