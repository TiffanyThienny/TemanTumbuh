"use client";

import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import type { EarningTransaction, Payout } from "@/lib/api/types";
import { formatDate, formatDateTime, formatIDR } from "@/lib/format";
import { ORDER_TYPE_LABELS } from "@/lib/status";
import { AsyncView, Banner, EmptyState, LoadingState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Icon } from "@/components/ui/icon";
import { FilterToolbar, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { Button } from "@/components/ui/button";
import { SimulatedPayoutLabel, StatusBadge } from "@/components/ui/badge";
import { TextField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { ListPager, Pagination, usePageRecovery } from "@/components/ui/pagination";

function csvEscape(v: unknown) {
  const s = String(v ?? "");
  return /[",\n;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}

function exportCsv(rows: EarningTransaction[]) {
  const header = ["tanggal", "kode_order", "sumber", "judul", "kotor", "komisi", "bersih", "status"];
  const lines = rows.map((r) => [r.created_at, r.order_code, r.source_type, r.title, r.gross_amount, r.commission_amount, r.net_amount, r.status].map(csvEscape).join(","));
  const blob = new Blob(["\uFEFF" + [header.join(","), ...lines].join("\n")], { type: "text/csv;charset=utf-8" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = `pendapatan-${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

const ymd = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

/** Quick periods (local calendar dates, inclusive); "Semua" clears the range. */
function presetRange(key: string, now = new Date()): { from: string; to: string } {
  const today = ymd(now);
  if (key === "month") return { from: ymd(new Date(now.getFullYear(), now.getMonth(), 1)), to: today };
  if (key === "3m") return { from: ymd(new Date(now.getFullYear(), now.getMonth() - 2, 1)), to: today };
  if (key === "year") return { from: ymd(new Date(now.getFullYear(), 0, 1)), to: today };
  return { from: "", to: "" };
}
const PRESETS = [
  { key: "all", label: "Semua waktu" },
  { key: "month", label: "Bulan ini" },
  { key: "3m", label: "3 bulan" },
  { key: "year", label: "Tahun ini" },
];

/** One summary card: the available balance large, the other figures beside it (all from the API). */
function EarningsSummaryCard({ s }: { s: { gross: number; commission: number; net: number; available: number; pending: number; paid_out: number } }) {
  const side = [
    { label: "Total bersih", value: s.net, hint: `Kotor ${formatIDR(s.gross)} · Komisi ${formatIDR(s.commission)}` },
    { label: "Tertunda", value: s.pending, hint: "Belum diperoleh atau sedang dicairkan." },
    { label: "Sudah dicairkan", value: s.paid_out, hint: "Diproses admin (simulasi)." },
  ];
  return (
    <section aria-label="Ringkasan pendapatan" className="mb-6 grid grid-cols-1 overflow-hidden rounded-xl border border-border bg-surface shadow-1 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
      <div className="flex flex-col justify-center gap-1 bg-primary-container p-5 text-on-primary-container sm:p-6">
        <p className="flex items-center gap-2 text-sm font-semibold">
          <Icon name="wallet" size={18} />
          Saldo tersedia
        </p>
        <p className="font-friendly text-3xl leading-10 font-extrabold tabular-nums">{formatIDR(s.available)}</p>
        <p className="text-xs">Sudah diperoleh dan menunggu pencairan oleh admin.</p>
      </div>
      <dl className="grid grid-cols-1 divide-y divide-border sm:grid-cols-3 sm:divide-x sm:divide-y-0">
        {side.map((f) => (
          <div key={f.label} className="min-w-0 p-5">
            <dt className="text-[13px] font-semibold text-on-surface-variant">{f.label}</dt>
            <dd className="mt-1">
              <span className="block font-friendly text-xl leading-7 font-extrabold tabular-nums">{formatIDR(f.value)}</span>
              <span className="mt-0.5 block text-xs text-muted">{f.hint}</span>
            </dd>
          </div>
        ))}
      </dl>
    </section>
  );
}

export default function TeacherEarningsPage() {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(1);
  const [tab, setTab] = useState<"tx" | "payouts">("tx");
  const range = { from: from || undefined, to: to || undefined };
  const rangeInvalid = Boolean(from && to && from > to);
  const summary = useApi((s) => teacherApi.earningsSummary(rangeInvalid ? {} : range, s), [from, to, rangeInvalid]);
  const tx = useApi((s) => teacherApi.earningsTransactions({ ...(rangeInvalid ? {} : range), page, page_size: 20 }, s), [from, to, page, rangeInvalid]);
  const [payoutPage, setPayoutPage] = useState(1);
  const payouts = useApi((s) => teacherApi.payouts({ page: payoutPage, page_size: 20 }, s), [payoutPage]);
  const payoutsRecovering = usePageRecovery(payouts.data, setPayoutPage, payouts.error);
  const resetRange = () => {
    setFrom("");
    setTo("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    // An invalid range is not sent, so it gets no "active" chips (the field error explains it).
    ...(from && !rangeInvalid ? [{ key: "from", label: `Dari: ${formatDate(from)}`, onClear: () => { setFrom(""); setPage(1); } }] : []),
    ...(to && !rangeInvalid ? [{ key: "to", label: `Sampai: ${formatDate(to)}`, onClear: () => { setTo(""); setPage(1); } }] : []),
  ];

  return (
    <>
      <PageHeader title="Pendapatan" description="Pendapatan dari penjualan materi dan konsultasi, dihitung oleh server. Pencairan masih simulasi." />
      <div className="mb-3 flex flex-wrap gap-2" role="group" aria-label="Periode cepat">
        {PRESETS.map((p) => {
          const r = presetRange(p.key);
          const on = from === r.from && to === r.to;
          return (
            <button
              key={p.key}
              type="button"
              aria-pressed={on}
              onClick={() => { setFrom(r.from); setTo(r.to); setPage(1); }}
              className={`h-9 rounded-full px-4 text-sm font-semibold transition-colors duration-(--tt-motion-fast) ${
                on ? "bg-primary text-on-primary" : "border border-border-strong/50 bg-surface text-on-surface-variant hover:bg-surface-variant"
              }`}
            >
              {p.label}
            </button>
          );
        })}
      </div>
      <FilterToolbar active={active} onReset={resetRange} label="Rentang tanggal pendapatan">
        <TextField label="Dari tanggal" type="date" value={from} max={to || undefined} className="w-full sm:w-44" onChange={(e) => { setFrom(e.target.value); setPage(1); }} />
        <TextField
          label="Sampai tanggal"
          type="date"
          value={to}
          min={from || undefined}
          className="w-full sm:w-44"
          error={rangeInvalid ? "Tanggal akhir harus sama atau setelah tanggal awal." : undefined}
          onChange={(e) => { setTo(e.target.value); setPage(1); }}
        />
      </FilterToolbar>
      <AsyncView state={summary} rows={2}>
        {(s) => <EarningsSummaryCard s={s} />}
      </AsyncView>
      <Tabs
        id="earnings-section"
        label="Bagian pendapatan"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: "tx", label: "Transaksi" },
          { value: "payouts", label: "Pencairan" },
        ]}
      />
      <TabPanel tabsId="earnings-section" value={tab}>
      {tab === "tx" ? (
        <AsyncView
          state={tx}
          isEmpty={(d) => d.data.length === 0}
          empty={
            <EmptyState
              icon="wallet"
              title={active.length ? "Tidak ada pendapatan pada rentang ini" : "Belum ada pendapatan"}
              description={active.length ? "Coba ubah rentang tanggal." : "Pendapatan dari penjualan materi dan konsultasi akan muncul di sini."}
              action={active.length ? <Button variant="secondary" onClick={resetRange}>Reset filter</Button> : undefined}
            />
          }
        >
          {(d) => (
            <>
              <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                <p className="text-xs text-muted">Ekspor mencakup baris di halaman ini saja.</p>
                <Button size="sm" variant="secondary" icon="download" onClick={() => exportCsv(d.data)}>
                  Ekspor CSV (halaman ini)
                </Button>
              </div>
              <DataTable<EarningTransaction>
                caption="Transaksi pendapatan"
                rows={d.data}
                rowKey={(r) => r.id}
                columns={[
                  { key: "d", header: "Tanggal", cell: (r) => formatDate(r.created_at) },
                  { key: "s", header: "Sumber", cell: (r) => <span><span className="font-semibold">{r.title}</span><span className="block text-xs text-muted">{ORDER_TYPE_LABELS[r.source_type] ?? r.source_type} · {r.order_code}</span></span> },
                  { key: "g", header: "Kotor", align: "right", cell: (r) => formatIDR(r.gross_amount) },
                  { key: "c", header: "Komisi", align: "right", cell: (r) => formatIDR(r.commission_amount) },
                  { key: "n", header: "Bersih", align: "right", cell: (r) => formatIDR(r.net_amount) },
                  { key: "st", header: "Status", cell: (r) => <StatusBadge domain="commission" value={r.status} /> },
                ]}
              />
              <Pagination meta={d.meta} onPage={setPage} />
            </>
          )}
        </AsyncView>
      ) : (
        // No Card around it: the table, empty and loading states are already elevated surfaces
        // (design-system §3: one elevation level per surface, no stacked shadows).
        <div className="space-y-3">
          <Banner tone="info">Pencairan diproses admin sebagai simulasi. Tidak ada dana yang ditransfer pada fase ini.</Banner>
          <AsyncView
            state={payouts}
            isEmpty={(d) => d.data.length === 0}
            empty={payoutsRecovering ? <LoadingState rows={3} /> : <EmptyState icon="wallet" title="Belum ada pencairan" description="Pencairan yang dibuat admin dari pendapatan berstatus Diperoleh akan muncul di sini." />}
          >
            {(d) => (
              <>
              <DataTable<Payout>
                caption="Riwayat pencairan"
                rows={d.data}
                rowKey={(p) => p.id}
                columns={[
                  { key: "d", header: "Dibuat", cell: (p) => formatDateTime(p.created_at) },
                  { key: "a", header: "Jumlah", align: "right", cell: (p) => formatIDR(p.amount) },
                  {
                    key: "s",
                    header: "Status",
                    cell: (p) => (
                      <span className="flex flex-wrap gap-1">
                        <StatusBadge domain="payout" value={p.status} />
                        {p.status === "PROCESSED_SIMULATED" ? <SimulatedPayoutLabel /> : null}
                      </span>
                    ),
                  },
                  { key: "pr", header: "Diproses", cell: (p) => formatDateTime(p.processed_at) },
                  { key: "n", header: "Catatan", cell: (p) => p.note ?? "–" },
                ]}
              />
              <ListPager meta={d.meta} count={d.data.length} onPage={setPayoutPage} />
              </>
            )}
          </AsyncView>
        </div>
      )}
      </TabPanel>
    </>
  );
}
