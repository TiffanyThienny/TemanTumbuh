"use client";

import Link from "next/link";
import { teacherApi } from "@/lib/api/teacher";
import { resolveFileUrl } from "@/lib/api/client";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime, formatIDR, formatNumber } from "@/lib/format";
import { useMe } from "@/components/shell/app-shell";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, HeroBanner, StatCard } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icon";
import { AreaChart } from "@/components/ui/charts";

/** A figure is shown only when the API really returned a number. */
function num(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}

const pad = (n: number) => String(n).padStart(2, "0");
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"];

/** The last `count` calendar months (oldest first) as inclusive YYYY-MM-DD ranges for the earnings API. */
function lastMonths(count: number, now: Date = new Date()) {
  const out: { label: string; from: string; to: string }[] = [];
  for (let i = count - 1; i >= 0; i--) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
    const last = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate();
    const ym = `${d.getFullYear()}-${pad(d.getMonth() + 1)}`;
    out.push({ label: MONTHS[d.getMonth()], from: `${ym}-01`, to: `${ym}-${pad(last)}` });
  }
  return out;
}

const viewAll = (href: string, text = "Lihat semua") => (
  <Link href={href} className="inline-flex items-center gap-0.5 rounded-md text-sm font-semibold text-primary hover:underline">
    {text}
    <Icon name="chevronRight" size={16} />
  </Link>
);

/** Net earnings per month for the last six months: one summary request per month, straight from the API. */
function EarningsTrend() {
  const state = useApi(
    (s) => Promise.all(lastMonths(6).map((m) => teacherApi.earningsSummary({ from: m.from, to: m.to }, s).then((r) => ({ label: m.label, value: r.net })))),
    [],
  );
  return (
    <Card icon="chart" title="Pendapatan bersih 6 bulan" actions={viewAll("/teacher/earnings", "Rincian")}>
      <AsyncView state={state} rows={3}>
        {(pts) => (
          <>
            <AreaChart data={pts} label="Pendapatan bersih per bulan" format={(n) => formatIDR(n)} />
            <p className="mt-1 text-xs text-muted">Per bulan kalender, setelah komisi platform.</p>
          </>
        )}
      </AsyncView>
    </Card>
  );
}

/** Available, pending and paid out (all time) as a stacked bar with three rows. */
function Balance() {
  const state = useApi((s) => teacherApi.earningsSummary({}, s), []);
  return (
    <Card icon="wallet" title="Saldo" actions={viewAll("/teacher/earnings", "Rincian")}>
      <AsyncView state={state} rows={2}>
        {(e) => {
          const rows = [
            { label: "Tersedia", value: e.available, dot: "bg-primary" },
            { label: "Tertunda", value: e.pending, dot: "bg-tertiary-container" },
            { label: "Sudah dicairkan", value: e.paid_out, dot: "bg-border-strong" },
          ];
          const total = rows.reduce((a, r) => a + r.value, 0);
          return (
            <>
              <div className="flex h-2.5 overflow-hidden rounded-full bg-surface-variant" aria-hidden="true">
                {total > 0 ? rows.map((r) => <span key={r.label} className={r.dot} style={{ width: `${(r.value / total) * 100}%` }} />) : null}
              </div>
              <dl className="mt-3 space-y-2 text-sm">
                {rows.map((r) => (
                  <div key={r.label} className="flex items-center justify-between gap-3">
                    <dt className="flex items-center gap-2 text-on-surface-variant">
                      <span className={`size-2.5 rounded-full ${r.dot}`} aria-hidden="true" />
                      {r.label}
                    </dt>
                    <dd className="font-semibold tabular-nums">{formatIDR(r.value)}</dd>
                  </div>
                ))}
              </dl>
            </>
          );
        }}
      </AsyncView>
    </Card>
  );
}

/** Things the teacher should act on, each counted by the API (status-filtered list totals). */
function TodoList({ pendingReview }: { pendingReview: number | null }) {
  const state = useApi(
    (s) =>
      Promise.all([
        teacherApi.bookings({ status: "WAITING_CONFIRMATION", scope: "upcoming", page: 1, page_size: 1 }, s),
        teacherApi.materials({ status: "REJECTED", page: 1, page_size: 1 }, s),
        teacherApi.materials({ status: "DRAFT", page: 1, page_size: 1 }, s),
      ]).then(([b, r, d]) => ({ confirm: b.meta.total, rejected: r.meta.total, drafts: d.meta.total })),
    [],
  );
  return (
    <Card icon="task" title="Perlu tindakan">
      <AsyncView state={state} rows={3}>
        {(c) => {
          const items = [
            { n: c.confirm, text: "konsultasi menunggu konfirmasi kamu", href: "/teacher/consultations", icon: "calendar", tone: "bg-accent-container text-on-accent-container" },
            { n: c.rejected, text: "materi ditolak, perbaiki lalu ajukan ulang", href: "/teacher/materials", icon: "error", tone: "bg-error-container text-on-error-container" },
            { n: c.drafts, text: "draf materi belum diajukan", href: "/teacher/materials", icon: "edit", tone: "bg-tertiary-container text-on-tertiary-container" },
            { n: pendingReview ?? 0, text: "materi sedang direview admin", href: "/teacher/materials", icon: "schedule", tone: "bg-info-container text-on-info-container" },
          ].filter((i) => i.n > 0);
          if (!items.length) return <p className="py-1 text-sm text-muted">Semua beres. Tidak ada yang perlu ditindaklanjuti sekarang.</p>;
          return (
            <ul className="-mx-2 space-y-0.5">
              {items.map((i) => (
                <li key={i.text}>
                  <Link href={i.href} className="flex items-center gap-3 rounded-lg px-2 py-2 hover:bg-surface-variant">
                    <span className={`flex size-8 shrink-0 items-center justify-center rounded-lg ${i.tone}`} aria-hidden="true">
                      <Icon name={i.icon} size={16} />
                    </span>
                    <span className="min-w-0 flex-1 text-sm">
                      <b className="tabular-nums">{formatNumber(i.n)}</b> {i.text}
                    </span>
                    <Icon name="chevronRight" size={16} className="shrink-0 text-muted" />
                  </Link>
                </li>
              ))}
            </ul>
          );
        }}
      </AsyncView>
    </Card>
  );
}

/** Best-selling materials of this teacher as a compact ranked list. */
function TopMaterials() {
  const state = useApi((s) => teacherApi.materials({ page: 1, page_size: 50 }, s), []);
  return (
    <Card icon="book" title="Materi terlaris" actions={viewAll("/teacher/materials", "Semua materi")}>
      <AsyncView
        state={state}
        rows={3}
        isEmpty={(r) => r.data.length === 0}
        empty={<p className="py-1 text-sm text-muted">Belum ada materi. Buat materi pertama kamu, lalu ajukan review ke admin.</p>}
      >
        {(r) => (
          <ol className="divide-y divide-border">
            {[...r.data]
              .sort((a, b) => b.sales_count - a.sales_count)
              .slice(0, 5)
              .map((m) => {
                const cover = resolveFileUrl(m.cover_url);
                return (
                  <li key={m.id}>
                    <Link href={`/teacher/materials/${m.id}`} className="-mx-2 flex items-center gap-3 rounded-lg px-2 py-2.5 hover:bg-surface-variant">
                      <span className="flex size-10 shrink-0 items-center justify-center overflow-hidden rounded-lg bg-secondary-container text-on-secondary-container" aria-hidden="true">
                        {cover ? (
                          // eslint-disable-next-line @next/next/no-img-element -- covers come from the API storage
                          <img src={cover} alt="" className="h-full w-full object-cover" />
                        ) : (
                          <Icon name="book" size={18} />
                        )}
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-sm font-semibold">{m.title}</span>
                        <span className="block truncate text-xs text-muted">
                          {m.price > 0 ? formatIDR(m.price) : m.subscription_eligible ? "Khusus langganan" : formatIDR(0)} · {formatNumber(m.sales_count)} terjual
                        </span>
                      </span>
                      <StatusBadge domain="material" value={m.status} />
                    </Link>
                  </li>
                );
              })}
          </ol>
        )}
      </AsyncView>
    </Card>
  );
}

export default function TeacherDashboardPage() {
  const me = useMe();
  const state = useApi((s) => teacherApi.dashboard(s), []);
  const upcoming = useApi((s) => teacherApi.bookings({ scope: "upcoming", page: 1, page_size: 5 }, s), []);
  const verification = me?.teacher_profile?.verification_status;

  return (
    <>
      <HeroBanner
        title={`Halo, ${me?.user.name ?? "Guru"}`}
        description="Pantau konsultasi, materi, dan pendapatan kamu di satu tempat."
        actions={
          <>
            <LinkButton href="/teacher/materials/create" icon="plus" size="sm">
              Buat Materi
            </LinkButton>
            <LinkButton href="/teacher/schedule" icon="calendar" variant="secondary" size="sm">
              Atur Jadwal
            </LinkButton>
          </>
        }
      />
      {verification && verification !== "VERIFIED" ? (
        <div className="mb-4">
          <Banner
            tone={verification === "REJECTED" ? "error" : "warning"}
            action={
              <LinkButton href="/teacher/profile" variant="secondary" size="sm">
                Lihat Profil
              </LinkButton>
            }
          >
            {verification === "PENDING"
              ? "Akun menunggu verifikasi admin. Kamu bisa menyiapkan draf materi, tetapi belum bisa mengajukan review atau membuka layanan konsultasi."
              : `Verifikasi ditolak${me?.teacher_profile?.rejection_reason ? `: ${me.teacher_profile.rejection_reason.trim().replace(/[.!?]$/, "")}.` : "."} Perbarui data lalu ajukan ulang.`}
          </Banner>
        </div>
      ) : null}
      <AsyncView state={state} rows={3}>
        {(d) => (
          <div className="space-y-4">
            <section aria-label="Ringkasan angka" className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
              <StatCard
                highlight
                icon="wallet"
                label="Pendapatan bersih"
                value={num(d.net_earnings) === null ? null : formatIDR(d.net_earnings)}
                chip={num(d.gross_sales) === null ? undefined : `Kotor ${formatIDR(d.gross_sales)}`}
                hint="Sejak awal, setelah komisi."
              />
              <StatCard icon="receipt" label="Penjualan materi" value={num(d.sales_count) === null ? null : formatNumber(d.sales_count)} hint="Total sejak awal." />
              <StatCard
                icon="book"
                label="Materi tayang"
                value={num(d.published_materials) === null ? null : formatNumber(d.published_materials)}
                chip={num(d.pending_materials) ? `${formatNumber(d.pending_materials)} menunggu review` : undefined}
                hint="Tampil di marketplace."
              />
              <StatCard icon="calendar" label="Konsultasi mendatang" value={num(d.upcoming_bookings) === null ? null : formatNumber(d.upcoming_bookings)} hint="Menunggu atau terkonfirmasi." />
            </section>

            <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
              <div className="min-w-0 space-y-4">
                <Card icon="calendar" title="Konsultasi mendatang" actions={viewAll("/teacher/consultations")}>
                  <AsyncView
                    state={upcoming}
                    rows={3}
                    isEmpty={(u) => u.data.length === 0}
                    empty={<p className="py-1 text-sm text-muted">Belum ada konsultasi mendatang. Atur jadwal agar orang tua bisa memesan.</p>}
                  >
                    {(u) => (
                      <ul className="divide-y divide-border">
                        {u.data.map((b) => {
                          const at = new Date(b.start_at);
                          return (
                            <li key={b.id} className="flex items-center gap-3 py-2.5">
                              <span className="flex w-11 shrink-0 flex-col items-center rounded-lg bg-secondary-container py-1 text-on-secondary-container" aria-hidden="true">
                                <span className="text-base leading-5 font-extrabold">{at.getDate()}</span>
                                <span className="text-[10px] font-bold uppercase">{MONTHS[at.getMonth()]}</span>
                              </span>
                              <div className="min-w-0 flex-1">
                                <p className="truncate text-sm font-semibold">{b.service.title}</p>
                                <p className="truncate text-xs text-muted">
                                  {b.parent.name} · {formatDateTime(b.start_at)}
                                </p>
                              </div>
                              <StatusBadge domain="booking" value={b.status} />
                            </li>
                          );
                        })}
                      </ul>
                    )}
                  </AsyncView>
                </Card>
                <EarningsTrend />
                <TopMaterials />
              </div>
              <div className="min-w-0 space-y-4">
                <TodoList pendingReview={num(d.pending_materials)} />
                <Balance />
                <Card icon="history" title="Aktivitas terbaru">
                  {!d.recent_activity?.length ? (
                    <p className="py-1 text-sm text-muted">Belum ada aktivitas. Hasil review materi akan muncul di sini.</p>
                  ) : (
                    <ul className="space-y-3">
                      {d.recent_activity.slice(0, 5).map((a, i) => (
                        <li key={`${a.created_at}-${i}`} className="flex gap-2.5">
                          <span className="mt-1.5 size-2 shrink-0 rounded-full bg-primary" aria-hidden="true" />
                          <div className="min-w-0">
                            <p className="text-sm leading-5 break-words">{a.title}</p>
                            <p className="text-xs text-muted">{formatDateTime(a.created_at)}</p>
                          </div>
                        </li>
                      ))}
                    </ul>
                  )}
                </Card>
              </div>
            </div>
          </div>
        )}
      </AsyncView>
    </>
  );
}
