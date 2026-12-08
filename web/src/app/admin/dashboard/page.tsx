"use client";

import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime, formatIDR, formatNumber } from "@/lib/format";
import { AUDIT_TARGET_LABELS, auditActionLabel, auditActionTone, statusMeta } from "@/lib/status";
import { useMe } from "@/components/shell/app-shell";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { Card, HeroBanner, SectionTitle, StatCard } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";
import { Icon } from "@/components/ui/icon";

/** A figure is shown only when the API really returned a number; otherwise the card says "Data tidak tersedia". */
function num(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}

/**
 * Status breakdown straight from the API response (orders_by_status / bookings_by_status).
 * Bars are a visual aid only: the same numbers are in the table, with labels in text.
 */
function StatusBreakdown({ title, domain, data }: { title: string; domain: "payment" | "booking"; data: Record<string, number> | null | undefined }) {
  const entries = Object.entries(data ?? {})
    .filter(([, v]) => typeof v === "number")
    .sort((a, b) => b[1] - a[1]);
  const total = entries.reduce((acc, [, v]) => acc + v, 0);
  const max = Math.max(1, ...entries.map(([, v]) => v));
  return (
    <Card title={title}>
      {entries.length === 0 ? (
        <p className="flex items-center gap-2 py-4 text-muted">
          <Icon name="chart" size={20} />
          Belum ada data untuk ditampilkan.
        </p>
      ) : (
        <>
          <table className="w-full text-sm">
            <caption className="sr-only">{title}</caption>
            <thead>
              <tr className="text-left text-muted">
                <th scope="col" className="py-1 font-semibold">
                  Status
                </th>
                <th scope="col" className="py-1 text-right font-semibold">
                  Jumlah
                </th>
                <th scope="col" className="hidden w-2/5 py-1 sm:table-cell">
                  <span className="sr-only">Perbandingan</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {entries.map(([k, v]) => {
                const pct = total ? Math.round((v / total) * 100) : 0;
                return (
                  <tr key={k} className="border-t border-border">
                    <td className="py-2 pr-2">{statusMeta(domain, k).label}</td>
                    <td className="py-2 text-right whitespace-nowrap tabular-nums">
                      {formatNumber(v)} <span className="text-xs text-muted">({pct}%)</span>
                    </td>
                    <td className="hidden py-2 pl-3 sm:table-cell" aria-hidden="true">
                      <div className="h-2.5 rounded-full bg-surface-variant">
                        <div className="h-2.5 rounded-full bg-primary" style={{ width: `${Math.max(2, Math.round((v / max) * 100))}%` }} title={`${formatNumber(v)} (${pct}%)`} />
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          <p className="mt-2 text-xs text-muted">Total {formatNumber(total)}. Persentase terhadap total; panjang batang dibandingkan dengan status terbanyak.</p>
        </>
      )}
    </Card>
  );
}

function QueueItem({ label, value, href, action, icon }: { label: string; value: number | null; href: string; action: string; icon: string }) {
  const waiting = value !== null && value > 0;
  return (
    <div className={`flex flex-wrap items-center gap-4 rounded-xl border p-4 ${waiting ? "border-tertiary-container bg-warning-container/50" : "border-border bg-surface"}`}>
      <span className={`flex size-11 shrink-0 items-center justify-center rounded-lg ${waiting ? "bg-tertiary-container text-on-tertiary-container" : "bg-success-container text-on-success-container"}`} aria-hidden="true">
        <Icon name={waiting ? icon : "check"} size={22} />
      </span>
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold text-on-surface-variant">{label}</p>
        <p className="font-friendly text-2xl leading-8 font-extrabold tabular-nums">
          {value === null ? <span className="text-base font-semibold text-on-surface-variant">Data tidak tersedia</span> : formatNumber(value)}
        </p>
      </div>
      <LinkButton href={href} variant={waiting ? "primary" : "secondary"} size="sm">
        {action}
      </LinkButton>
    </div>
  );
}

const DOT: Record<"success" | "error" | "info", string> = { success: "bg-success", error: "bg-error", info: "bg-info" };

export default function AdminDashboardPage() {
  const me = useMe();
  const state = useApi((s) => adminApi.dashboard(s), []);
  return (
    <>
      <HeroBanner
        eyebrow="Panel Admin"
        title={`Halo, ${me?.user.name ?? "Admin"}`}
        description="Ringkasan platform TemanTumbuh. Semua angka berasal dari server; angka yang tidak disediakan API ditandai “Data tidak tersedia”."
        actions={
          <>
            <LinkButton href="/admin/teachers" icon="shield">
              Verifikasi guru
            </LinkButton>
            <LinkButton href="/admin/materials" icon="book" variant="secondary">
              Review materi
            </LinkButton>
          </>
        }
      />
      <AsyncView state={state} rows={4}>
        {(d) => (
          <div className="space-y-8">
            <section aria-labelledby="dash-people">
              <SectionTitle id="dash-people">Pengguna dan konten</SectionTitle>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
                <StatCard icon="users" label="Akun orang tua" value={num(d.parents) === null ? null : formatNumber(d.parents)} hint="Semua akun berperan orang tua." />
                <StatCard icon="shield" label="Akun guru" value={num(d.teachers) === null ? null : formatNumber(d.teachers)} hint="Semua akun berperan guru, termasuk yang belum terverifikasi." />
                <StatCard icon="card" label="Langganan aktif" value={num(d.active_subscriptions) === null ? null : formatNumber(d.active_subscriptions)} hint="Status aktif dan belum berakhir." />
                <StatCard icon="book" label="Total materi" value={null} unavailableReason="Ringkasan dasbor belum menyediakan jumlah seluruh materi." />
              </div>
            </section>

            <section aria-labelledby="dash-money">
              <SectionTitle id="dash-money">Keuangan</SectionTitle>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <StatCard
                  icon="receipt"
                  label="Nilai pesanan lunas (bruto)"
                  value={num(d.revenue_total) === null ? null : formatIDR(d.revenue_total)}
                  hint="Jumlah total seluruh pesanan berstatus Lunas, sejak awal, sebelum komisi."
                />
                <StatCard
                  icon="wallet"
                  label="Komisi platform"
                  value={num(d.commission_total) === null ? null : formatIDR(d.commission_total)}
                  hint="Komisi berstatus diperoleh atau sudah dibayarkan."
                />
              </div>
            </section>

            <Card title="Perlu ditinjau">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <QueueItem icon="shield" label="Verifikasi guru menunggu" value={num(d.pending_verifications)} href="/admin/teachers" action="Tinjau guru" />
                <QueueItem icon="book" label="Materi menunggu review" value={num(d.pending_materials)} href="/admin/materials" action="Tinjau materi" />
              </div>
            </Card>

            <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
              <StatusBreakdown title="Pesanan per status" domain="payment" data={d.orders_by_status} />
              <StatusBreakdown title="Konsultasi per status" domain="booking" data={d.bookings_by_status} />
            </div>

            <Card title="Aktivitas admin terbaru" actions={<LinkButton href="/admin/audit-logs" variant="ghost" size="sm">Lihat log audit</LinkButton>}>
              {d.recent_audit?.length ? (
                <ul className="divide-y divide-border">
                  {d.recent_audit.map((a) => (
                    <li key={a.id} className="flex gap-3 py-3">
                      <span className={`mt-1.5 size-2.5 shrink-0 rounded-full ${DOT[auditActionTone(a.action)]}`} aria-hidden="true" />
                      <div className="min-w-0">
                        <p className="font-semibold break-words">{auditActionLabel(a.action)}</p>
                        <p className="text-xs text-muted">
                          {a.actor_name ?? a.actor_id ?? "Sistem"} · {formatDateTime(a.created_at)}
                          {a.target_type ? ` · ${AUDIT_TARGET_LABELS[a.target_type] ?? a.target_type}` : ""}
                        </p>
                      </div>
                    </li>
                  ))}
                </ul>
              ) : (
                <EmptyState icon="history" title="Belum ada aktivitas" description="Tindakan admin akan tercatat di sini." />
              )}
            </Card>
          </div>
        )}
      </AsyncView>
    </>
  );
}
