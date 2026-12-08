import type { Metadata } from "next";
import Link from "next/link";
import { connection } from "next/server";
import { BrandMark } from "@/components/ui/brand";
import { buttonClasses } from "@/components/ui/button-styles";
import { NatureScene } from "@/components/landing/nature-scene";
import { apiBaseUrl } from "@/lib/env";
import { formatIDR } from "@/lib/format";
import type { Plan, PlanAccess } from "@/lib/api/types";

export const metadata: Metadata = {
  title: { absolute: "TemanTumbuh · Jadi guru pertama si kecil di rumah" },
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
  {
    title: "Belajar dasar, gratis",
    body: "Angka, huruf, kosakata dan benda sehari-hari, lengkap dengan suara dan gambar untuk dipandu orang tua.",
    tone: "bg-primary-container text-on-primary-container",
    icon: "M4 19V5a2 2 0 0 1 2-2h12v16H6a2 2 0 0 0-2 2zm4-12h6",
  },
  {
    title: "Main Ajaib",
    body: "Tebak Benda dengan kamera, Benda Kesayanganku, Gerak & Joget dan Menggambar Ajaib. Gambar kamera diproses di HP dan tidak disimpan.",
    tone: "bg-accent-container text-on-accent-container",
    icon: "M12 3l2.4 5.2L20 9l-4 4 1 6-5-3-5 3 1-6-4-4 5.6-.8z",
  },
  {
    title: "Materi dari guru",
    body: "Lembar kerja dan panduan kegiatan buatan guru PAUD: beli satuan atau buka lewat paket langganan.",
    tone: "bg-info-container text-on-info-container",
    icon: "M6 4h9l3 3v13H6zm3 7h6m-6 4h6",
  },
  {
    title: "Konsultasi guru",
    body: "Pesan jadwal tanya-jawab dengan guru lewat chat atau video call, langsung di aplikasi.",
    tone: "bg-tertiary-container text-on-tertiary-container",
    icon: "M4 5h16v10H8l-4 4zm4 4h8",
  },
];

const MAGIC = [
  { title: "Tebak Benda", body: "Arahkan kamera ke benda di rumah, aplikasi menebak dan menyebut namanya." },
  { title: "Benda Kesayanganku", body: "Foto dan beri nama mainan sendiri, lalu main tebak-tebakan bersama." },
  { title: "Gerak & Joget", body: "Menari mengikuti Tumbu dan musik; gerakannya dinilai langsung di HP." },
  { title: "Menggambar Ajaib", body: "Ikuti garis putus-putus dengan jari: garis, bentuk, angka, huruf dan gambar." },
];

const STEPS = [
  { title: "Daftar sebagai orang tua", body: "Cukup email dan kata sandi di aplikasi Android. Si kecil tidak perlu akun." },
  { title: "Pilih kegiatan hari ini", body: "Beberapa menit sehari, Ayah atau Bunda yang memandu dan mendampingi." },
  { title: "Lihat perkembangannya", body: "Bintang, laporan singkat dan saran kegiatan berikutnya." },
];

function FeatureIcon({ d, tone }: { d: string; tone: string }) {
  return (
    <span className={`flex size-12 shrink-0 items-center justify-center rounded-full ${tone}`} aria-hidden="true">
      <svg viewBox="0 0 24 24" width={24} height={24} fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round">
        <path d={d} />
      </svg>
    </span>
  );
}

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

export default async function LandingPage() {
  const plans = await loadPlans();
  const singles = plans?.filter((p) => p.access !== "ALL") ?? [];
  return (
    <div className="min-h-dvh bg-background">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-md focus:bg-surface focus:p-2">
        Lewati ke konten
      </a>
      <header className="sticky top-0 z-30 border-b border-border bg-background/95 backdrop-blur">
        <div className="mx-auto flex h-header max-w-6xl items-center gap-4 px-4 sm:px-6">
          <Link href="/" className="rounded-md" aria-label="TemanTumbuh, beranda">
            <BrandMark />
          </Link>
          <nav aria-label="Bagian halaman" className="ml-auto hidden items-center gap-1 md:flex">
            <a href="#fitur" className={buttonClasses("ghost", "sm")}>Fitur</a>
            <a href="#main-ajaib" className={buttonClasses("ghost", "sm")}>Main Ajaib</a>
            <a href="#paket" className={buttonClasses("ghost", "sm")}>Paket</a>
            <a href="#guru" className={buttonClasses("ghost", "sm")}>Untuk Guru</a>
          </nav>
          <div className="ml-auto flex items-center gap-2 md:ml-2">
            <Link href="/login" className={buttonClasses("secondary", "sm")}>Masuk</Link>
            <Link href="/register" className={`${buttonClasses("primary", "sm")} hidden sm:inline-flex`}>Daftar Guru</Link>
          </div>
        </div>
      </header>

      <main id="main">
        {/* Hero */}
        <section className="bg-linear-to-b from-secondary-container to-background">
          <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 pt-12 pb-16 sm:px-6 lg:grid-cols-2 lg:pt-20">
            <div>
              <p className="inline-flex rounded-full border border-border bg-surface px-4 py-1.5 text-sm font-semibold text-primary">
                Untuk anak usia 3–6 tahun
              </p>
              <h1 className="mt-5 font-friendly text-4xl leading-[44px] font-extrabold text-balance sm:text-5xl sm:leading-[56px]">
                Jadi guru pertama si kecil, mulai dari rumah
              </h1>
              <p className="mt-5 max-w-xl text-lg leading-7 text-on-surface-variant">
                TemanTumbuh menyiapkan kegiatan belajar singkat yang dipandu Ayah dan Bunda: angka, huruf, kosakata, benda di sekitar,
                gerak dan menggambar. Ditambah materi dan konsultasi dari guru PAUD.
              </p>
              <div className="mt-8 flex flex-wrap gap-3">
                <a href="#fitur" className={buttonClasses("primary")}>Lihat isi aplikasi</a>
                <a href="#guru" className={buttonClasses("secondary")}>Saya guru</a>
              </div>
              <p className="mt-4 text-sm text-muted">Orang tua memakai aplikasi Android TemanTumbuh. Situs ini untuk guru dan admin.</p>
            </div>
            <div className="mx-auto w-full max-w-lg">
              <NatureScene />
            </div>
          </div>
        </section>

        {/* Features */}
        <section id="fitur" aria-labelledby="fitur-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
            <h2 id="fitur-title" className="font-friendly text-3xl leading-10 font-extrabold">Isi TemanTumbuh</h2>
            <p className="mt-2 max-w-2xl text-on-surface-variant">Semua kegiatan dibuka dan didampingi orang tua. Si kecil belajar sambil bermain, tidak sendirian di depan layar.</p>
            <ul className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              {FEATURES.map((f) => (
                <li key={f.title} className="rounded-2xl border border-border bg-surface p-6 shadow-1">
                  <FeatureIcon d={f.icon} tone={f.tone} />
                  <h3 className="mt-4 font-friendly text-lg leading-6 font-extrabold">{f.title}</h3>
                  <p className="mt-2 text-sm leading-5 text-on-surface-variant">{f.body}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* Main Ajaib */}
        <section id="main-ajaib" aria-labelledby="ajaib-title" className="scroll-mt-20 bg-accent-container/50">
          <div className="mx-auto grid max-w-6xl gap-10 px-4 py-16 sm:px-6 lg:grid-cols-[2fr_3fr]">
            <div>
              <h2 id="ajaib-title" className="font-friendly text-3xl leading-10 font-extrabold">Main Ajaib</h2>
              <p className="mt-3 text-on-surface-variant">
                Permainan interaktif yang berjalan langsung di HP. Gambar kamera hanya diproses saat bermain, tidak disimpan dan tidak dikirim ke server.
              </p>
              <p className="mt-4 rounded-xl bg-surface p-4 text-sm font-semibold text-on-surface">
                Coba gratis 3 hari, satu kali per akun. Tidak ada tagihan otomatis.
              </p>
            </div>
            <ul className="grid gap-4 sm:grid-cols-2">
              {MAGIC.map((m) => (
                <li key={m.title} className="rounded-2xl bg-surface p-5 shadow-1">
                  <h3 className="font-friendly text-lg leading-6 font-extrabold">{m.title}</h3>
                  <p className="mt-1 text-sm leading-5 text-on-surface-variant">{m.body}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* Plans */}
        <section id="paket" aria-labelledby="paket-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
            <h2 id="paket-title" className="font-friendly text-3xl leading-10 font-extrabold">Paket langganan bulanan</h2>
            <p className="mt-2 max-w-2xl text-on-surface-variant">
              Pilih yang dibutuhkan: materi saja, permainan ajaib saja, atau keduanya. Tidak diperpanjang otomatis; perpanjang dengan membeli lagi di aplikasi.
            </p>
            {plans && plans.length ? (
              <ul className="mt-8 grid gap-4 md:grid-cols-3">
                {plans.map((p) => (
                  <PlanCard key={p.id} plan={p} best={p.access === "ALL" && singles.length >= 2} />
                ))}
              </ul>
            ) : (
              <p className="mt-8 rounded-xl border border-border bg-surface p-6 text-on-surface-variant" role="status">
                Daftar paket sedang tidak dapat dimuat. Paket dan harga terbaru selalu tampil di aplikasi.
              </p>
            )}
          </div>
        </section>

        {/* Steps */}
        <section aria-labelledby="cara-title" className="bg-secondary-container">
          <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
            <h2 id="cara-title" className="font-friendly text-3xl leading-10 font-extrabold text-on-secondary-container">Cara memulai</h2>
            <ol className="mt-8 grid gap-6 md:grid-cols-3">
              {STEPS.map((s, i) => (
                <li key={s.title} className="flex gap-4">
                  <span className="flex size-10 shrink-0 items-center justify-center rounded-full bg-primary font-friendly text-lg font-extrabold text-on-primary" aria-hidden="true">
                    {i + 1}
                  </span>
                  <div>
                    <h3 className="font-friendly text-lg leading-6 font-extrabold text-on-secondary-container">{s.title}</h3>
                    <p className="mt-1 text-sm leading-5 text-on-secondary-container">{s.body}</p>
                  </div>
                </li>
              ))}
            </ol>
          </div>
        </section>

        {/* Teachers */}
        <section id="guru" aria-labelledby="guru-title" className="scroll-mt-20">
          <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
            <div className="grid items-center gap-8 rounded-3xl bg-primary p-8 text-on-primary sm:p-12 lg:grid-cols-[3fr_2fr]">
              <div>
                <h2 id="guru-title" className="font-friendly text-3xl leading-10 font-extrabold">Untuk guru PAUD</h2>
                <ul className="mt-5 flex flex-col gap-3">
                  <li>Jual lembar kerja dan panduan kegiatan ke orang tua di seluruh Indonesia.</li>
                  <li>Buka jadwal konsultasi lewat chat atau video call, dengan harga yang Anda tentukan.</li>
                  <li>Pantau penjualan dan pendapatan di dasbor guru.</li>
                </ul>
              </div>
              <div className="flex flex-col gap-3 lg:items-end">
                <Link href="/register" className="inline-flex h-control items-center justify-center rounded-full bg-surface px-6 font-semibold text-primary hover:bg-surface-variant">
                  Daftar sebagai guru
                </Link>
                <Link href="/login" className="inline-flex h-control items-center justify-center rounded-full border border-on-primary px-6 font-semibold text-on-primary hover:bg-primary-hover">
                  Masuk ke dasbor
                </Link>
              </div>
            </div>
          </div>
        </section>
      </main>

      <footer className="border-t border-border">
        <div className="mx-auto flex max-w-6xl flex-col gap-2 px-4 py-8 text-sm text-muted sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <BrandMark />
          <p>© TemanTumbuh. Pembayaran diproses oleh Midtrans.</p>
        </div>
      </footer>
    </div>
  );
}
