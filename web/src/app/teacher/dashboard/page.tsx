"use client";

import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime, formatIDR, formatNumber } from "@/lib/format";
import { useMe } from "@/components/shell/app-shell";
import { AsyncView, Banner, EmptyState } from "@/components/ui/states";
import { Card, HeroBanner, SectionTitle, StatCard } from "@/components/ui/layout";
import { Icon } from "@/components/ui/icon";
import { LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";

/** A figure is shown only when the API really returned a number. */
function num(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}

export default function TeacherDashboardPage() {
  const me = useMe();
  const state = useApi((s) => teacherApi.dashboard(s), []);
  const upcoming = useApi((s) => teacherApi.bookings({ scope: "upcoming", page: 1, page_size: 5 }, s), []);
  const verification = me?.teacher_profile?.verification_status;

  return (
    <>
      <HeroBanner
        eyebrow="Dasbor Guru"
        title={`Halo, ${me?.user.name ?? "Guru"}`}
        description="Ringkasan materi, konsultasi, dan pendapatan kamu. Semua angka dihitung oleh server."
        actions={
          <>
            <LinkButton href="/teacher/materials/create" icon="plus">
              Buat Materi
            </LinkButton>
            <LinkButton href="/teacher/schedule" icon="calendar" variant="secondary">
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
          <div className="space-y-8">
            <section aria-labelledby="t-dash-materials">
              <SectionTitle id="t-dash-materials">Materi dan konsultasi</SectionTitle>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                <StatCard icon="book" label="Materi tayang" value={num(d.published_materials) === null ? null : formatNumber(d.published_materials)} hint="Disetujui admin dan tampil di marketplace." />
                <StatCard icon="schedule" label="Menunggu review" value={num(d.pending_materials) === null ? null : formatNumber(d.pending_materials)} hint="Sedang ditinjau admin." />
                <StatCard icon="calendar" label="Konsultasi mendatang" value={num(d.upcoming_bookings) === null ? null : formatNumber(d.upcoming_bookings)} hint="Menunggu konfirmasi atau sudah terkonfirmasi." />
              </div>
            </section>
            <section aria-labelledby="t-dash-earnings">
              <SectionTitle
                id="t-dash-earnings"
                action={
                  <LinkButton href="/teacher/earnings" variant="ghost" size="sm">
                    Lihat rincian
                  </LinkButton>
                }
              >
                Pendapatan
              </SectionTitle>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                <StatCard
                  icon="wallet"
                  label="Pendapatan bersih (total)"
                  value={num(d.net_earnings) === null ? null : formatIDR(d.net_earnings)}
                  hint={num(d.gross_sales) === null ? undefined : `Kotor ${formatIDR(d.gross_sales)}, setelah dikurangi komisi platform.`}
                />
                <StatCard icon="receipt" label="Penjualan materi" value={num(d.sales_count) === null ? null : formatNumber(d.sales_count)} hint="Jumlah penjualan materi sejak awal." />
                <StatCard icon="chart" label="Pendapatan bulan ini" value={null} unavailableReason="Ringkasan dasbor belum menyediakan pendapatan per bulan. Pilih rentang tanggal di halaman Pendapatan." />
              </div>
            </section>
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
              <Card
                title="Konsultasi mendatang"
                actions={
                  <LinkButton href="/teacher/consultations" variant="ghost" size="sm">
                    Lihat semua
                  </LinkButton>
                }
              >
                <AsyncView
                  state={upcoming}
                  rows={3}
                  isEmpty={(u) => u.data.length === 0}
                  empty={<p className="py-2 text-muted">Belum ada konsultasi mendatang. Atur jadwal agar orang tua bisa memesan.</p>}
                >
                  {(u) => (
                    <ul className="divide-y divide-border">
                      {u.data.map((b) => (
                        <li key={b.id} className="flex items-center gap-3 py-3">
                          <span className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-accent-container text-on-accent-container" aria-hidden="true">
                            <Icon name="calendar" size={20} />
                          </span>
                          <div className="min-w-0 flex-1">
                            <p className="font-semibold break-words">{b.service.title}</p>
                            <p className="text-xs text-muted">
                              {b.parent.name} · {formatDateTime(b.start_at)}
                            </p>
                          </div>
                          <StatusBadge domain="booking" value={b.status} />
                        </li>
                      ))}
                    </ul>
                  )}
                </AsyncView>
              </Card>
              <Card title="Aktivitas terbaru">
                {!d.recent_activity?.length ? (
                  <EmptyState title="Belum ada aktivitas" description="Hasil review materi dan aktivitas lain akan muncul di sini." />
                ) : (
                  <ul className="divide-y divide-border">
                    {d.recent_activity.map((a, i) => (
                      <li key={`${a.created_at}-${i}`} className="flex gap-3 py-3">
                        <span className="mt-1.5 size-2.5 shrink-0 rounded-full bg-primary" aria-hidden="true" />
                        <div className="min-w-0">
                          <p className="font-semibold break-words">{a.title}</p>
                          <p className="text-xs text-muted">{formatDateTime(a.created_at)}</p>
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </Card>
            </div>
          </div>
        )}
      </AsyncView>
    </>
  );
}
