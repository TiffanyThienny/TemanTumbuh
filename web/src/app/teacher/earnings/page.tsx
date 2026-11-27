"use client";

import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import type { EarningTransaction, Payout } from "@/lib/api/types";
import { formatDate, formatDateTime, formatIDR } from "@/lib/format";
import { ORDER_TYPE_LABELS } from "@/lib/status";
import { AsyncView, Banner, EmptyState, LoadingState } from "@/components/ui/states";
import { PageHeader, StatCard, TabPanel, Tabs } from "@/components/ui/layout";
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
      <PageHeader title="Pendapatan" description="Ringkasan dan rincian pendapatan dari penjualan materi dan konsultasi. Semua angka dihitung oleh server; pencairan pada fase ini adalah simulasi." />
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
        {(s) => (
          <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <StatCard icon="wallet" label="Total bersih" value={formatIDR(s.net)} hint={`Kotor ${formatIDR(s.gross)} · Komisi ${formatIDR(s.commission)}`} />
            <StatCard icon="check" label="Tersedia" value={formatIDR(s.available)} hint="Sudah diperoleh dan belum masuk pencairan." />
            <StatCard icon="schedule" label="Tertunda" value={formatIDR(s.pending)} hint="Belum diperoleh, atau sedang dalam pencairan." />
            <StatCard icon="receipt" label="Sudah dicairkan" value={formatIDR(s.paid_out)} hint="Pencairan diproses admin (simulasi)." />
          </div>
        )}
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
