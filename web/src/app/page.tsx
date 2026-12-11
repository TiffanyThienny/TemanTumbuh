import type { Metadata } from "next";
import Link from "next/link";
import { connection } from "next/server";
import { BrandMark } from "@/components/ui/brand";
import { FamilyScene, FeatureArt, Hills, KidCheer, LeafSprig, PhonePreview } from "@/components/landing/illustrations";
import { androidAppUrl, apiBaseUrl } from "@/lib/env";
import { formatIDR } from "@/lib/format";
import type { Plan, PlanAccess } from "@/lib/api/types";

export const metadata: Metadata = {
  title: { absolute: "TemanTumbuh · Temani setiap langkah kecil si kecil" },
  description:
    "TemanTumbuh membantu orang tua anak usia 3–6 tahun belajar bersama di rumah: angka, huruf, kosakata, permainan ajaib, materi guru dan konsultasi.",
};

/** Active plans from the public API (ADR 0024). Prices and names always come from the server. */
async function loadPlans(): Promise<Plan[] | null> {
  await connection(); // read the live plans on each request, never at build time
  try {
    const res = await fetch(`${apiBaseUrl()}/api/v1/subscription-plans`, {
      cache: "no-store",
      headers: { Accept: "application/json" },
      signal: AbortSignal.timeout(4000),
    });
    if (!res.ok) return null;
    const json = (await res.json()) as { data?: Plan[] };
    return (json.data ?? []).filter((p) => p.is_active && p.duration_days >= 28 && p.duration_days <= 31);
  } catch {
    return null;
  }
}

const ACCESS_TAG: Record<PlanAccess, { label: string; tone: string }> = {
  MATERIALS: { label: "Materi", tone: "bg-info-container text-on-info-container" },
  AI: { label: "Fitur AI", tone: "bg-accent-container text-on-accent-container" },
  ALL: { label: "Materi + AI", tone: "bg-primary-container text-on-primary-container" },
};

const FEATURES = [
  { art: "learn", title: "Belajar Dasar", body: "Angka, huruf, kosakata dan benda sehari-hari. Gratis.", tone: "from-tertiary-container/50" },
  { art: "magic", title: "Main Ajaib", body: "Tebak benda dengan kamera, joget dan menggambar.", tone: "from-info-container/80" },
  { art: "shop", title: "Materi dari Guru", body: "Lembar kerja dan panduan buatan guru PAUD.", tone: "from-accent-container/70" },
  { art: "progress", title: "Pantau Belajar", body: "Hari belajar, bintang dan ringkasan tiap kegiatan.", tone: "from-primary-container" },
  { art: "consult", title: "Konsultasi Guru", body: "Tanya-jawab lewat chat atau video call.", tone: "from-secondary-container/90" },
] as const;

const PROMISES = [
  { title: "Foto tetap di HP", body: "Kamera di permainan ajaib diproses langsung di HP. Tidak ada foto atau video anak yang disimpan atau dikirim.", icon: "M7 11V8a5 5 0 0 1 10 0v3M5 11h14v10H5z" },
  { title: "Orang tua yang memandu", body: "Setiap kegiatan dibuka dan didampingi Ayah atau Bunda. Si kecil tidak punya akun dan tidak bermain sendirian.", icon: "M12 21s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 11c0 5.5-7 10-7 10z" },
  { title: "Tanpa tagihan otomatis", body: "Langganan tidak diperpanjang sendiri. Pembayaran lewat Midtrans dan selalu dicek oleh server.", icon: "M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6" },
];

const FAQ = [
  { q: "Untuk usia berapa TemanTumbuh?", a: "Untuk anak usia 3–6 tahun yang belajar bersama orang tua di rumah." },
  { q: "Apakah TemanTumbuh gratis?", a: "Belajar dasar (angka, huruf, kosakata, benda) gratis. Main Ajaib dan materi langganan memakai paket berbayar; Main Ajaib bisa dicoba gratis 3 hari, satu kali per akun." },
  { q: "Apakah foto anak dikirim ke server?", a: "Tidak. Gambar kamera hanya diproses di HP selama bermain. Foto di Benda Kesayanganku juga hanya tersimpan di HP." },
  { q: "Saya guru PAUD, bagaimana cara bergabung?", a: "Daftar di situs ini sebagai guru. Setelah admin memverifikasi akun, kamu bisa menjual materi dan membuka jadwal konsultasi." },
];

function Check() {
  return (
    <svg viewBox="0 0 24 24" width={20} height={20} className="mt-0.5 shrink-0 text-success" fill="none" stroke="currentColor" strokeWidth={2.5} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M5 12l5 5 9-11" />
    </svg>
  );
}

function PlanCard({ plan, best }: { plan: Plan; best: boolean }) {
  const tag = ACCESS_TAG[plan.access ?? "MATERIALS"];
  return (
    <li
      className={`flex flex-col rounded-2xl border bg-surface p-6 shadow-1 ${best ? "border-primary ring-2 ring-primary" : "border-border"}`}
    >
      <div className="flex items-center justify-between gap-2">
        <span className={`rounded-full px-3 py-1 text-xs font-semibold ${tag.tone}`}>{tag.label}</span>
        {best ? <span className="rounded-full bg-success-container px-3 py-1 text-xs font-semibold text-on-success-container">Paling hemat</span> : null}
      </div>
      <h3 className="mt-4 font-friendly text-xl leading-7 font-extrabold">{plan.name}</h3>
      <p className="mt-1 font-friendly text-3xl leading-10 font-extrabold text-primary">
        {formatIDR(plan.price)}
        <span className="text-base font-semibold text-muted"> / {plan.duration_days} hari</span>
      </p>
      {plan.description ? <p className="mt-2 text-sm leading-5 text-on-surface-variant">{plan.description}</p> : null}
      {plan.benefits?.length ? (
        <ul className="mt-4 flex flex-col gap-2 text-sm">
          {plan.benefits.map((b) => (
            <li key={b} className="flex gap-2">
              <Check />
              <span>{b}</span>
            </li>
          ))}
        </ul>
      ) : null}
    </li>
  );
}

function SunBurst({ flip = false }: { flip?: boolean }) {
  return (
    <svg viewBox="0 0 28 28" width={28} height={28} className={`shrink-0 ${flip ? "-scale-x-100" : ""}`} aria-hidden="true">
      <g className="stroke-tertiary-container" strokeWidth="3" strokeLinecap="round">
        <path d="M4 6l6 5" />
        <path d="M2 16h8" />
        <path d="M5 25l6-5" />
      </g>
    </svg>
  );
}

function SectionTitle({ id, children }: { id: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center justify-center gap-3 text-center">
      <SunBurst />
      <h2 id={id} className="font-friendly text-2xl leading-8 font-extrabold text-balance sm:text-3xl sm:leading-10">
        {children}
      </h2>
      <SunBurst flip />
    </div>
  );
}

function DownloadIcon() {
  return (
    <svg viewBox="0 0 24 24" width={20} height={20} fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M12 4v11m0 0l-4-4m4 4l4-4M5 20h14" />
    </svg>
  );
}

export default async function LandingPage() {
  const plans = await loadPlans();
  const singles = plans?.filter((p) => p.access !== "ALL") ?? [];
  const appUrl = androidAppUrl();
  const download = appUrl ?? "#unduh";
  const external = appUrl ? { target: "_blank", rel: "noopener noreferrer" } : {};
  const year = new Date().getFullYear();
  const pill = "inline-flex h-11 items-center justify-center gap-2 rounded-full px-6 font-semibold transition-colors duration-(--tt-motion-fast)";
  return (
    <div className="min-h-dvh overflow-x-clip bg-background">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-md focus:bg-surface focus:p-2">
        Lewati ke konten
      </a>
      <header className="sticky top-0 z-30 bg-background/85 backdrop-blur">
        <div className="mx-auto flex h-header max-w-6xl items-center gap-4 px-4 sm:px-6">
          <Link href="/" className="rounded-md" aria-label="TemanTumbuh, beranda">
            <BrandMark />
          </Link>
          <nav aria-label="Bagian halaman" className="mx-auto hidden items-center gap-1 lg:flex">
            <a href="#main" aria-current="page" className="relative px-3 py-2 text-sm font-semibold text-on-surface after:absolute after:inset-x-3 after:-bottom-0.5 after:h-0.5 after:rounded-full after:bg-primary">
              Beranda
            </a>
            {[
              ["#fitur", "Fitur"],
              ["#paket", "Paket"],
              ["#guru", "Untuk Guru"],
              ["#faq", "FAQ"],
            ].map(([href, label]) => (
              <a key={href} href={href} className="rounded-md px-3 py-2 text-sm font-semibold text-on-surface-variant transition-colors hover:text-on-surface">
                {label}
              </a>
            ))}
          </nav>
          <div className="ml-auto flex items-center gap-2 lg:ml-0">
            <Link href="/login" className="rounded-full px-4 py-2 text-sm font-semibold text-primary hover:bg-primary-container">Masuk</Link>
            <a href={download} {...external} className={`${pill} h-10 bg-primary px-5 text-sm text-on-primary hover:bg-primary-hover max-sm:!hidden`}>
              <DownloadIcon />
              Unduh Aplikasi
            </a>
            <details className="relative lg:hidden">
              <summary className="flex size-10 cursor-pointer list-none items-center justify-center rounded-full hover:bg-surface-variant [&::-webkit-details-marker]:hidden" aria-label="Menu">
                <svg viewBox="0 0 24 24" width={22} height={22} fill="none" stroke="currentColor" strokeWidth={2.4} strokeLinecap="round" aria-hidden="true">
                  <path d="M4 7h16M4 12h16M4 17h16" />
                </svg>
              </summary>
              <nav aria-label="Menu" className="absolute right-0 mt-2 flex w-48 flex-col rounded-xl border border-border bg-surface p-2 shadow-2">
                {[
                  ["#fitur", "Fitur"],
                  ["#paket", "Paket"],
                  ["#guru", "Untuk Guru"],
                  ["#faq", "FAQ"],
                  [download, "Unduh Aplikasi"],
                ].map(([href, label]) => (
                  <a key={label} href={href} className="rounded-lg px-3 py-2.5 text-sm font-semibold hover:bg-surface-variant">
                    {label}
                  </a>
                ))}
              </nav>
            </details>
          </div>
        </div>
      </header>

      <main id="main">
        {/* Hero */}
        <section className="relative">
          <div className="relative mx-auto grid max-w-6xl items-center gap-8 px-4 pt-8 pb-10 sm:px-6 lg:grid-cols-[1fr_1.15fr] lg:pt-10">
            <div className="relative">
              <svg viewBox="0 0 40 40" className="absolute top-14 right-2 hidden h-10 w-10 sm:block lg:right-6" aria-hidden="true">
                <g className="stroke-tertiary-container" strokeWidth="4" strokeLinecap="round">
                  <path d="M8 4l4 10" />
                  <path d="M22 2v12" />
                  <path d="M34 8l-6 9" />
                </g>
              </svg>
              <p className="inline-flex rounded-full bg-secondary-container px-4 py-1.5 text-sm font-semibold text-on-secondary-container">Untuk anak usia 3–6 tahun</p>
              <h1 className="mt-5 font-friendly text-[40px] leading-[46px] font-extrabold text-balance sm:text-[52px] sm:leading-[58px]">
                Temani Setiap Langkah Kecil, <span className="text-accent">Tumbuhkan Potensi</span> Besarnya.
              </h1>
              <svg viewBox="0 0 220 12" className="mt-2 h-3 w-48" aria-hidden="true">
                <path d="M4 8C60 2 150 2 216 7" className="stroke-accent-decor" strokeWidth="5" fill="none" strokeLinecap="round" />
              </svg>
              <p className="mt-4 max-w-xl text-lg leading-7 text-on-surface-variant">
                TemanTumbuh membantu Ayah dan Bunda menjadi guru pertama si kecil di rumah: kegiatan belajar singkat, permainan ajaib, materi dan konsultasi dari guru PAUD.
              </p>
              <div className="mt-7 flex flex-wrap gap-3">
                <a href={download} {...external} className={`${pill} bg-primary text-on-primary hover:bg-primary-hover`}>
                  <DownloadIcon />
                  Unduh Aplikasi
                </a>
                <a href="#fitur" className={`${pill} border border-primary bg-surface text-primary hover:bg-primary-container`}>
                  Pelajari Lebih Lanjut
                  <span aria-hidden="true">→</span>
                </a>
              </div>
            </div>
            <div className="mx-auto w-full max-w-2xl lg:-mr-6">
              <FamilyScene />
            </div>
          </div>
        </section>

        {/* Features */}
        <section id="fitur" aria-labelledby="fitur-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
            <SectionTitle id="fitur-title">Fitur Unggulan untuk Mendukung Perkembangan Anak</SectionTitle>
            <ul className="mt-8 grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-5">
              {FEATURES.map((f, i) => (
                <li key={f.title} className={`flex flex-col items-center rounded-3xl border border-border/70 bg-linear-to-b to-surface px-4 pt-6 pb-5 text-center shadow-1 transition-transform duration-(--tt-motion-fast) hover:-translate-y-1 ${f.tone} ${i === FEATURES.length - 1 ? "col-span-2 md:col-span-1" : ""}`}>
                  <span className="flex size-20 items-center justify-center rounded-full bg-surface/80">
                    <FeatureArt kind={f.art} size={56} />
                  </span>
                  <h3 className="mt-3 font-friendly text-base leading-6 font-extrabold">{f.title}</h3>
                  <p className="mt-1 text-sm leading-5 text-on-surface-variant">{f.body}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* App preview */}
        <section aria-labelledby="app-title" className="relative overflow-hidden bg-linear-to-b from-background via-secondary-container/50 to-background">
          <LeafSprig className="pointer-events-none absolute -bottom-4 left-0 hidden h-56 w-32 opacity-80 md:block" />
          <LeafSprig className="pointer-events-none absolute right-4 bottom-6 hidden h-28 w-16 opacity-70 lg:block" />
          <div className="relative mx-auto grid max-w-6xl items-center gap-10 px-4 py-14 sm:px-6 lg:grid-cols-2">
            <figure className="relative m-0">
              <div aria-hidden="true" className="absolute inset-x-6 top-10 bottom-8 rounded-[48%] bg-primary-container/70 blur-sm" />
              <PhonePreview />
              <figcaption className="mt-3 text-center text-xs text-muted">Contoh tampilan aplikasi untuk orang tua.</figcaption>
            </figure>
            <div>
              <h2 id="app-title" className="font-friendly text-3xl leading-10 font-extrabold text-balance">Belajar Jadi Lebih Menyenangkan, Didampingi dengan Hati</h2>
              <p className="mt-3 text-on-surface-variant">Beberapa menit sehari sudah cukup. TemanTumbuh membantu Ayah dan Bunda:</p>
              <ul className="mt-5 flex flex-col gap-3">
                {[
                  "Memilih kegiatan yang pas untuk usia si kecil",
                  "Melihat hari belajar dan bintang setiap minggu",
                  "Mendapat materi dan saran dari guru PAUD",
                ].map((t) => (
                  <li key={t} className="flex gap-2.5">
                    <Check />
                    <span>{t}</span>
                  </li>
                ))}
              </ul>
              <a href={download} {...external} className={`${pill} mt-7 bg-primary text-on-primary hover:bg-primary-hover`}>
                <DownloadIcon />
                Unduh Aplikasi Sekarang
              </a>
            </div>
          </div>
        </section>

        {/* Plans */}
        <section id="paket" aria-labelledby="paket-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-14 sm:px-6">
            <SectionTitle id="paket-title">Paket Langganan</SectionTitle>
            <p className="mx-auto mt-3 max-w-2xl text-center text-on-surface-variant">
              Materi saja, permainan ajaib saja, atau keduanya. Tidak diperpanjang otomatis; perpanjang dengan membeli lagi di aplikasi.
            </p>
            {plans && plans.length ? (
              <ul className="mt-8 grid gap-4 md:grid-cols-3">
                {plans.map((p) => (
                  <PlanCard key={p.id} plan={p} best={p.access === "ALL" && singles.length >= 2} />
                ))}
              </ul>
            ) : (
              <p className="mt-8 rounded-xl border border-border bg-surface p-6 text-center text-on-surface-variant" role="status">
                Daftar paket sedang tidak dapat dimuat. Paket dan harga terbaru selalu tampil di aplikasi.
              </p>
            )}
          </div>
        </section>

        {/* Promises (instead of testimonials: only statements that are true for the product) */}
        <section aria-labelledby="janji-title">
          <div className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
            <SectionTitle id="janji-title">Janji Kami untuk Keluarga</SectionTitle>
            <ul className="mt-8 grid gap-4 md:grid-cols-3">
              {PROMISES.map((p) => (
                <li key={p.title} className="flex gap-4 rounded-2xl border border-border bg-surface p-5 shadow-1">
                  <span className="flex size-12 shrink-0 items-center justify-center rounded-full bg-secondary-container text-on-secondary-container" aria-hidden="true">
                    <svg viewBox="0 0 24 24" width={22} height={22} fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
                      <path d={p.icon} />
                    </svg>
                  </span>
                  <div>
                    <h3 className="font-friendly text-base leading-6 font-extrabold">{p.title}</h3>
                    <p className="mt-1 text-sm leading-5 text-on-surface-variant">{p.body}</p>
                  </div>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* Teachers */}
        <section id="guru" aria-labelledby="guru-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
            <div className="grid items-center gap-6 rounded-3xl border border-border bg-surface p-6 shadow-1 sm:p-10 lg:grid-cols-[auto_1fr_auto]">
              <span className="hidden rounded-2xl bg-secondary-container p-3 lg:block">
                <FeatureArt kind="consult" />
              </span>
              <div>
                <h2 id="guru-title" className="font-friendly text-2xl leading-8 font-extrabold">Untuk Guru PAUD</h2>
                <ul className="mt-3 flex flex-col gap-2 text-on-surface-variant">
                  <li className="flex gap-2"><Check /><span>Jual lembar kerja dan panduan kegiatan ke orang tua di seluruh Indonesia.</span></li>
                  <li className="flex gap-2"><Check /><span>Buka jadwal konsultasi lewat chat atau video call dengan tarif sendiri.</span></li>
                  <li className="flex gap-2"><Check /><span>Pantau penjualan dan pendapatan di dasbor guru.</span></li>
                </ul>
              </div>
              <div className="flex flex-col gap-2 sm:flex-row lg:flex-col">
                <Link href="/register" className={`${pill} bg-primary text-on-primary hover:bg-primary-hover`}>Daftar sebagai guru</Link>
                <Link href="/login" className={`${pill} border border-primary text-primary hover:bg-primary-container`}>Masuk ke dasbor</Link>
              </div>
            </div>
          </div>
        </section>

        {/* FAQ */}
        <section id="faq" aria-labelledby="faq-title" className="scroll-mt-20">
          <div className="mx-auto max-w-3xl px-4 py-12 sm:px-6">
            <SectionTitle id="faq-title">Pertanyaan yang Sering Diajukan</SectionTitle>
            <div className="mt-8 flex flex-col gap-3">
              {FAQ.map((f) => (
                <details key={f.q} className="group rounded-2xl border border-border bg-surface px-5 py-4 shadow-1">
                  <summary className="flex cursor-pointer list-none items-center justify-between gap-3 font-semibold [&::-webkit-details-marker]:hidden">
                    {f.q}
                    <span className="text-xl leading-none text-primary transition-transform group-open:rotate-45" aria-hidden="true">+</span>
                  </summary>
                  <p className="mt-2 text-sm leading-6 text-on-surface-variant">{f.a}</p>
                </details>
              ))}
            </div>
          </div>
        </section>

        {/* Closing banner */}
        <section id="unduh" aria-labelledby="unduh-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 pt-6 pb-14 sm:px-6">
            <div className="relative flex flex-col items-center gap-5 overflow-hidden rounded-[40px] bg-linear-to-r from-secondary-container to-primary-container px-6 pt-6 text-center text-on-secondary-container sm:flex-row sm:pt-0 sm:pr-10 sm:pl-4 sm:text-left">
              <KidCheer className="h-32 w-32 shrink-0 self-center sm:h-44 sm:w-44 sm:self-end" />
              <div className="flex-1 py-2 sm:py-8">
                <h2 id="unduh-title" className="-rotate-2 font-friendly text-3xl leading-10 font-extrabold text-primary sm:text-4xl sm:leading-[48px]">Mari tumbuh bersama TemanTumbuh!</h2>
                <svg viewBox="0 0 220 12" className="mx-auto mt-1 h-3 w-48 -rotate-2 sm:mx-0" aria-hidden="true">
                  <path d="M4 8C60 2 150 2 216 7" className="stroke-tertiary-container" strokeWidth="5" fill="none" strokeLinecap="round" />
                </svg>
                <p className="mt-2 text-sm">
                  {appUrl ? "Unduh aplikasi Android TemanTumbuh dan daftar gratis sebagai orang tua." : "Aplikasi Android TemanTumbuh untuk orang tua. Tautan unduhan akan tampil di sini saat aplikasi tersedia."}
                </p>
              </div>
              {appUrl ? (
                <a href={appUrl} {...external} className={`${pill} mb-6 h-14 bg-surface px-8 text-primary shadow-2 hover:bg-surface-variant sm:mb-0`}>
                  <DownloadIcon />
                  Unduh Aplikasi
                </a>
              ) : (
                <span className={`${pill} mb-6 h-14 bg-surface px-8 text-primary shadow-2 sm:mb-0`}>Segera tersedia</span>
              )}
            </div>
          </div>
        </section>
      </main>

      <footer className="relative">
        <div className="mx-auto flex max-w-6xl flex-col items-center gap-4 px-4 py-8 text-sm sm:px-6 md:flex-row md:justify-between">
          <BrandMark />
          <nav aria-label="Tautan bawah" className="flex flex-wrap justify-center gap-x-5 gap-y-2 text-on-surface-variant">
            <a href="#fitur" className="hover:text-on-surface hover:underline">Fitur</a>
            <a href="#paket" className="hover:text-on-surface hover:underline">Paket</a>
            <a href="#guru" className="hover:text-on-surface hover:underline">Untuk Guru</a>
            <a href="#faq" className="hover:text-on-surface hover:underline">FAQ</a>
            <Link href="/login" className="hover:text-on-surface hover:underline">Masuk</Link>
          </nav>
        </div>
        <p className="relative z-10 pb-4 text-center text-xs text-on-surface-variant">© {year} TemanTumbuh. Tumbuh bersama, selangkah demi selangkah. Pembayaran diproses oleh Midtrans.</p>
        <Hills className="-mt-6 block h-16 w-full sm:h-20" />
      </footer>
    </div>
  );
}
