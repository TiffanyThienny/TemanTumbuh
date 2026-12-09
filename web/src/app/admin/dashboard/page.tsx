"use client";

import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { formatDate, formatDateTime, formatIDR, formatNumber } from "@/lib/format";
import { AUDIT_TARGET_LABELS, ORDER_TYPE_LABELS, auditActionLabel, auditActionTone, statusMeta } from "@/lib/status";
import { useMe } from "@/components/shell/app-shell";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { Card, HeroBanner, SectionTitle, StatCard } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";
import { Icon } from "@/components/ui/icon";
import { StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/table";
import { BarChart, DonutChart } from "@/components/ui/charts";
import { MaterialTile } from "@/components/dashboard/material-tile";

/** A figure is shown only when the API really returned a number; otherwise the card says "Data tidak tersedia". */
function num(v: unknown): number | null {
  return typeof v === "number" && Number.isFinite(v) ? v : null;
}

/** Entries of a status map from the API, largest first, with readable labels. */
function statusPoints(domain: "payment" | "booking", data: Record<string, number> | null | undefined) {
  return Object.entries(data ?? {})
    .filter(([, v]) => typeof v === "number")
    .sort((x, y) => y[1] - x[1])
    .map(([k, v]) => ({ label: statusMeta(domain, k).label, value: v }));
}

function NoChartData() {
  return (
    <p className="flex items-center gap-2 py-6 opacity-80">
      <Icon name="chart" size={20} />
      Belum ada data untuk ditampilkan.
    </p>
  );
}

function QueueItem({ label, value, href, action, icon }: { label: string; value: number | null; href: string; action: string; icon: string }) {
  const waiting = value !== null && value > 0;
  return (
    <div className={`flex flex-wrap items-center gap-4 rounded-2xl border p-4 ${waiting ? "border-tertiary-container bg-warning-container/50" : "border-border bg-surface"}`}>
      <span className={`flex size-10 shrink-0 items-center justify-center rounded-xl ${waiting ? "bg-tertiary-container text-on-tertiary-container" : "bg-success-container text-on-success-container"}`} aria-hidden="true">
        <Icon name={waiting ? icon : "check"} size={20} />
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
        description="Ringkasan platform TemanTumbuh. Semua angka berasal dari server; angka yang tidak disediakan API ditandai â€œData tidak tersediaâ€."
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
        {(d) => {
          const orders = statusPoints("payment", d.orders_by_status);
          const bookings = statusPoints("booking", d.bookings_by_status);
          return (
            <div className="space-y-6">
              <section aria-label="Ringkasan angka">
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
                  <StatCard
                    highlight
                    icon="receipt"
                    label="Nilai pesanan lunas"
                    value={num(d.revenue_total) === null ? null : formatIDR(d.revenue_total)}
                    chip={num(d.commission_total) === null ? undefined : `Komisi ${formatIDR(d.commission_total)}`}
                    hint="Total pesanan berstatus Lunas sejak awal, sebelum komisi."
                  />
                  <StatCard icon="users" label="Akun orang tua" value={num(d.parents) === null ? null : formatNumber(d.parents)} hint="Semua akun berperan orang tua." />
                  <StatCard
                    icon="shield"
                    label="Akun guru"
                    value={num(d.teachers) === null ? null : formatNumber(d.teachers)}
                    chip={num(d.pending_verifications) ? `${formatNumber(d.pending_verifications)} menunggu verifikasi` : undefined}
                    hint="Termasuk yang belum terverifikasi."
                  />
                  <StatCard icon="card" label="Langganan aktif" value={num(d.active_subscriptions) === null ? null : formatNumber(d.active_subscriptions)} hint="Status aktif dan belum berakhir." />
                </div>
              </section>

              <div className="grid grid-cols-1 items-start gap-4 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
                <Card icon="chart" title="Pesanan per status">
                  {orders.length ? <BarChart data={orders} label="Pesanan per status" /> : <NoChartData />}
                  <p className="mt-3 text-xs text-muted">Jumlah pesanan menurut status pembayaran, dari server.</p>
                </Card>
                <Card icon="calendar" title="Konsultasi per status">
                  {bookings.length ? <DonutChart data={bookings.slice(0, 6)} label="Konsultasi per status" centerLabel="konsultasi" /> : <NoChartData />}
                </Card>
              </div>

              <Card icon="flag" title="Perlu ditinjau">
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <QueueItem icon="shield" label="Verifikasi guru menunggu" value={num(d.pending_verifications)} href="/admin/teachers" action="Tinjau guru" />
                  <QueueItem icon="book" label="Materi menunggu review" value={num(d.pending_materials)} href="/admin/materials" action="Tinjau materi" />
                </div>
              </Card>

              <LatestMaterials />

              <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
                <RecentOrders />
                <Card icon="history" title="Aktivitas admin" actions={<LinkButton href="/admin/audit-logs" variant="ghost" size="sm">Log audit</LinkButton>}>
                  {d.recent_audit?.length ? (
                    <ul className="divide-y divide-border">
                      {d.recent_audit.slice(0, 6).map((a) => (
                        <li key={a.id} className="flex gap-3 py-3">
                          <span className={`mt-1.5 size-2.5 shrink-0 rounded-full ${DOT[auditActionTone(a.action)]}`} aria-hidden="true" />
                          <div className="min-w-0">
                            <p className="font-semibold break-words">{auditActionLabel(a.action)}</p>
                            <p className="text-xs text-muted">
                              {a.actor_name ?? a.actor_id ?? "Sistem"} Â· {formatDateTime(a.created_at)}
                              {a.target_type ? ` Â· ${AUDIT_TARGET_LABELS[a.target_type] ?? a.target_type}` : ""}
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
            </div>
          );
        }}
      </AsyncView>
    </>
  );
}

/** Newest materials (review queue first, as the admin list orders them), as cover cards. */
function LatestMaterials() {
  const state = useApi((s) => adminApi.materials({ page: 1, page_size: 4 }, s), []);
  return (
    <section aria-labelledby="dash-materials">
      <SectionTitle
        id="dash-materials"
        action={
          <LinkButton href="/admin/materials" variant="ghost" size="sm" icon="chevronRight">
            Semua materi
          </LinkButton>
        }
      >
        Materi terbaru
      </SectionTitle>
      <AsyncView state={state} rows={2} isEmpty={(r) => r.data.length === 0} empty={<p className="text-muted">Belum ada materi.</p>}>
        {(r) => (
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {r.data.map((m, i) => (
              <MaterialTile key={m.id} material={m} index={i} href={`/admin/materials/${m.id}`} />
            ))}
          </div>
        )}
      </AsyncView>
    </section>
  );
}

/** Five newest orders with a status pill. */
function RecentOrders() {
  const state = useApi((s) => adminApi.orders({ page: 1, page_size: 5 }, s), []);
  return (
    <Card icon="receipt" title="Pesanan terbaru" actions={<LinkButton href="/admin/transactions" variant="ghost" size="sm">Semua transaksi</LinkButton>}>
      <AsyncView state={state} rows={3} isEmpty={(r) => r.data.length === 0} empty={<p className="text-muted">Belum ada pesanan.</p>}>
        {(r) => (
          <DataTable
            plain
            caption="Pesanan terbaru"
            rows={r.data}
            rowKey={(o) => o.id}
            columns={[
              { key: "code", header: "Pesanan", cell: (o) => <span className="text-[13px] font-semibold whitespace-nowrap">{o.order_code}</span> },
              { key: "type", header: "Jenis", cell: (o) => ORDER_TYPE_LABELS[o.type] ?? o.type },
              { key: "amt", header: "Total", align: "right", cell: (o) => formatIDR(o.total_amount) },
              { key: "st", header: "Status", cell: (o) => <StatusBadge domain="payment" value={o.status} /> },
              { key: "at", header: "Dibuat", hideOnMobile: true, cell: (o) => <span className="whitespace-nowrap text-muted">{formatDate(o.created_at)}</span> },
            ]}
          />
        )}
      </AsyncView>
    </Card>
  );
}
