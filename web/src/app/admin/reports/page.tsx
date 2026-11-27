"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import type { RevenuePoint, UserReport } from "@/lib/api/types";
import { formatDate, formatDateTime, formatIDR, formatNumber, jakartaDateString } from "@/lib/format";
import { REPORT_TARGET_LABELS, statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, StatCard, TabPanel, Tabs, Toolbar } from "@/components/ui/layout";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { Button } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { SelectField, TextArea, TextField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { useToast } from "@/components/ui/toast";
import { FormDialog } from "@/components/admin/form-dialog";

const REPORT_STATUS_OPTIONS = statusOptions("report");
const TARGET_OPTIONS = Object.entries(REPORT_TARGET_LABELS).map(([value, label]) => ({ value, label }));

function UserReportsTab() {
  const toast = useToast();
  const [status, setStatus] = useState("OPEN");
  const [target, setTarget] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.reports({ status, target_type: target, page, page_size: pageSize }, s), [status, target, page, pageSize]);
  const [active, setActive] = useState<UserReport | null>(null);
  const [outcome, setOutcome] = useState<"RESOLVED" | "DISMISSED">("RESOLVED");
  const [resolution, setResolution] = useState("");
  const [error, setError] = useState<string>();

  const open = (r: UserReport, o: "RESOLVED" | "DISMISSED") => {
    setActive(r);
    setOutcome(o);
    setResolution("");
    setError(undefined);
  };

  const submit = async () => {
    if (!active) return false;
    if (resolution.trim().length < 3) {
      setError("Catatan penyelesaian wajib diisi, minimal 3 karakter.");
      return false;
    }
    await adminApi.resolveReport(active.id, { status: outcome, resolution: resolution.trim() });
    toast.success(outcome === "RESOLVED" ? "Laporan diselesaikan." : "Laporan diabaikan.");
    state.reload();
    return true;
  };

  const reset = () => {
    setStatus("");
    setTarget("");
    setPage(1);
  };
  const activeFilters: ActiveFilter[] = [
    ...(status ? [{ key: "status", label: optionLabel("Status", REPORT_STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []),
    ...(target ? [{ key: "target", label: optionLabel("Jenis target", TARGET_OPTIONS, target), onClear: () => { setTarget(""); setPage(1); } }] : []),
  ];

  return (
    <>
      <FilterToolbar active={activeFilters} onReset={reset} label="Filter laporan pengguna">
        <SelectField label="Status" value={status} placeholder="Semua status" options={REPORT_STATUS_OPTIONS} className="w-full sm:w-48" onChange={(e) => { setStatus(e.target.value); setPage(1); }} />
        <SelectField label="Jenis target" value={target} placeholder="Semua jenis" options={TARGET_OPTIONS} className="w-full sm:w-48" onChange={(e) => { setTarget(e.target.value); setPage(1); }} />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="flag"
            title="Tidak ada laporan"
            description={status === "OPEN" && !target ? "Tidak ada laporan yang perlu ditindaklanjuti." : "Tidak ada laporan yang cocok dengan filter ini."}
            action={activeFilters.length ? <Button variant="secondary" onClick={reset}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<UserReport>
              caption="Laporan pengguna"
              rows={d.data}
              rowKey={(r) => r.id}
              columns={[
                {
                  key: "t",
                  header: "Target",
                  cell: (r) => (
                    <div>
                      <p className="font-semibold">{REPORT_TARGET_LABELS[r.target_type] ?? r.target_type}</p>
                      <p className="text-xs text-muted">
                        <code>{r.target_id}</code>
                      </p>
                    </div>
                  ),
                },
                { key: "r", header: "Alasan", cell: (r) => <span className="whitespace-pre-line">{r.reason}</span> },
                { key: "by", header: "Pelapor", cell: (r) => r.reporter_name ?? "–", hideOnMobile: true },
                {
                  key: "s",
                  header: "Status",
                  cell: (r) => (
                    <div>
                      <StatusBadge domain="report" value={r.status} />
                      {r.resolution ? <p className="mt-1 text-xs text-muted">{r.resolution}</p> : null}
                    </div>
                  ),
                },
                { key: "d", header: "Dilaporkan", cell: (r) => formatDateTime(r.created_at), hideOnMobile: true },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (r) =>
                    r.status === "OPEN" ? (
                      <div className="flex flex-wrap gap-1">
                        <Button size="sm" onClick={() => open(r, "RESOLVED")}>
                          Selesaikan
                        </Button>
                        <Button size="sm" variant="secondary" onClick={() => open(r, "DISMISSED")}>
                          Abaikan
                        </Button>
                      </div>
                    ) : (
                      <span className="text-muted">–</span>
                    ),
                },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
      <FormDialog
        open={active !== null}
        onClose={() => setActive(null)}
        title={outcome === "RESOLVED" ? "Selesaikan laporan" : "Abaikan laporan"}
        description={active ? `Laporan ${REPORT_TARGET_LABELS[active.target_type] ?? active.target_type}: ${active.reason}` : undefined}
        submitLabel={outcome === "RESOLVED" ? "Selesaikan" : "Abaikan"}
        wide={false}
        onSubmit={submit}
      >
        <SelectField
          label="Hasil"
          required
          value={outcome}
          options={[
            { value: "RESOLVED", label: "Selesai (ditindaklanjuti)" },
            { value: "DISMISSED", label: "Diabaikan (tidak ada pelanggaran)" },
          ]}
          onChange={(e) => setOutcome(e.target.value as "RESOLVED" | "DISMISSED")}
        />
        <TextArea
          label="Catatan penyelesaian"
          required
          value={resolution}
          error={error}
          maxLength={1000}
          onChange={(e) => {
            setResolution(e.target.value);
            setError(undefined);
          }}
        />
      </FormDialog>
    </>
  );
}

function daysAgo(n: number) {
  return jakartaDateString(new Date(Date.now() - n * 86400000));
}

function RevenueTab() {
  const [from, setFrom] = useState(() => daysAgo(29));
  const [to, setTo] = useState(() => jakartaDateString());
  const state = useApi((s) => adminApi.revenue({ from, to }, s).then((d) => d ?? []), [from, to]);
  return (
    <>
      <Toolbar>
        <TextField label="Dari tanggal" type="date" required value={from} max={to} className="w-full sm:w-44" onChange={(e) => e.target.value && setFrom(e.target.value)} />
        <TextField label="Sampai tanggal" type="date" required value={to} min={from} className="w-full sm:w-44" onChange={(e) => e.target.value && setTo(e.target.value)} />
      </Toolbar>
      <AsyncView state={state} isEmpty={(d) => d.length === 0} empty={<EmptyState icon="chart" title="Belum ada pendapatan" description="Tidak ada pesanan lunas pada rentang tanggal ini." />}>
        {(rows) => {
          const total = rows.reduce((acc, r) => ({ gross: acc.gross + r.gross, commission: acc.commission + r.commission, orders: acc.orders + r.orders }), { gross: 0, commission: 0, orders: 0 });
          return (
            <>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                <StatCard icon="receipt" label="Pendapatan kotor" value={formatIDR(total.gross)} hint="Jumlah nilai harian dari laporan server pada rentang ini." />
                <StatCard icon="wallet" label="Komisi platform" value={formatIDR(total.commission)} hint="Jumlah komisi harian dari laporan server." />
                <StatCard icon="chart" label="Pesanan lunas" value={formatNumber(total.orders)} hint="Jumlah pesanan harian dari laporan server." />
              </div>
              <DataTable<RevenuePoint & { _total?: boolean }>
                caption="Pendapatan per hari"
                rows={[...rows, { date: "Total", ...total, _total: true }]}
                rowKey={(r) => r.date}
                columns={[
                  { key: "d", header: "Tanggal", cell: (r) => (r._total ? <strong>Total</strong> : formatDate(r.date)) },
                  { key: "o", header: "Pesanan", align: "right", cell: (r) => (r._total ? <strong>{formatNumber(r.orders)}</strong> : formatNumber(r.orders)) },
                  { key: "g", header: "Kotor", align: "right", cell: (r) => (r._total ? <strong>{formatIDR(r.gross)}</strong> : formatIDR(r.gross)) },
                  { key: "c", header: "Komisi", align: "right", cell: (r) => (r._total ? <strong>{formatIDR(r.commission)}</strong> : formatIDR(r.commission)) },
                ]}
              />
            </>
          );
        }}
      </AsyncView>
    </>
  );
}

export default function AdminReportsPage() {
  const [tab, setTab] = useState<"reports" | "revenue">("reports");
  return (
    <>
      <PageHeader title="Laporan" description="Tindak lanjuti laporan dari pengguna dan lihat pendapatan per hari dari server." />
      <Tabs
        id="report-kind"
        label="Jenis laporan"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: "reports", label: "Laporan Pengguna" },
          { value: "revenue", label: "Pendapatan" },
        ]}
      />
      <TabPanel tabsId="report-kind" value={tab}>
        {tab === "reports" ? <UserReportsTab /> : <RevenueTab />}
      </TabPanel>
    </>
  );
}
