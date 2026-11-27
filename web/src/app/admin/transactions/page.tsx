"use client";

import Link from "next/link";
import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { useDebounced } from "@/lib/hooks/use-debounced";
import type { Order, Payout, Refund } from "@/lib/api/types";
import { formatDate, formatDateTime, formatIDR, jakartaDateString } from "@/lib/format";
import { ORDER_TYPE_LABELS, statusOptions } from "@/lib/status";
import { AsyncView, EmptyState, LoadingState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { SimulatedPayoutLabel, StatusBadge } from "@/components/ui/badge";
import { SearchField, SelectField, TextField } from "@/components/ui/field";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { DataTable } from "@/components/ui/table";
import { ListPager, Pagination, usePageRecovery } from "@/components/ui/pagination";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { FormDialog } from "@/components/admin/form-dialog";
import { SrOnly } from "@/components/ui/sr-only";

type Tab = "orders" | "refunds" | "payouts";
type AdminOrder = Order & { parent?: { id: string; name: string } };

const PAYMENT_STATUS_OPTIONS = statusOptions("payment");
const REFUND_STATUS_OPTIONS = statusOptions("refund");
const TYPE_OPTIONS = Object.entries(ORDER_TYPE_LABELS).map(([value, label]) => ({ value, label }));

const PAYOUT_SIMULATION_LABEL = "Simulasi — tidak ada dana yang ditransfer";

function OrdersTab() {
  const [status, setStatus] = useState("");
  const [type, setType] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const dq = useDebounced(q, 350);
  // Same rule as the teacher earnings filter: a typed "from" after "to" is reported on the field
  // and the invalid range is not sent (the date pickers' min/max do not stop typed input).
  const rangeInvalid = Boolean(from && to && from > to);
  const range = rangeInvalid ? {} : { from, to };
  const state = useApi((s) => adminApi.orders({ status, type, ...range, q: dq, page, page_size: pageSize }, s), [status, type, from, to, rangeInvalid, dq, page, pageSize]);
  const set = <T,>(fn: (v: T) => void) => (v: T) => {
    fn(v);
    setPage(1);
  };
  const resetAll = () => {
    setQ("");
    setStatus("");
    setType("");
    setFrom("");
    setTo("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    ...(q.trim() ? [{ key: "q", label: `Kode: "${q.trim()}"`, onClear: () => set(setQ)("") }] : []),
    ...(status ? [{ key: "status", label: optionLabel("Status", PAYMENT_STATUS_OPTIONS, status), onClear: () => set(setStatus)("") }] : []),
    ...(type ? [{ key: "type", label: optionLabel("Jenis", TYPE_OPTIONS, type), onClear: () => set(setType)("") }] : []),
    // An invalid range is not sent, so it gets no "active" chips (the field error explains it).
    ...(from && !rangeInvalid ? [{ key: "from", label: `Dari: ${formatDate(from)}`, onClear: () => set(setFrom)("") }] : []),
    ...(to && !rangeInvalid ? [{ key: "to", label: `Sampai: ${formatDate(to)}`, onClear: () => set(setTo)("") }] : []),
  ];
  const filtered = active.length > 0;
  return (
    <>
      <FilterToolbar active={active} onReset={resetAll} label="Filter pesanan">
        <SearchField label="Cari kode pesanan" value={q} className="w-full sm:w-60" onValueChange={set(setQ)} />
        <SelectField label="Status" value={status} placeholder="Semua status" options={PAYMENT_STATUS_OPTIONS} className="w-full sm:w-52" onChange={(e) => set(setStatus)(e.target.value)} />
        <SelectField label="Jenis" value={type} placeholder="Semua jenis" options={TYPE_OPTIONS} className="w-full sm:w-44" onChange={(e) => set(setType)(e.target.value)} />
        <TextField label="Dari tanggal" type="date" value={from} max={to || jakartaDateString()} className="w-full sm:w-44" onChange={(e) => set(setFrom)(e.target.value)} />
        <TextField
          label="Sampai tanggal"
          type="date"
          value={to}
          min={from || undefined}
          className="w-full sm:w-44"
          error={rangeInvalid ? "Tanggal akhir harus sama atau setelah tanggal awal." : undefined}
          onChange={(e) => set(setTo)(e.target.value)}
        />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="receipt"
            title={filtered ? "Pesanan tidak ditemukan" : "Belum ada pesanan"}
            description={filtered ? "Coba ubah kata kunci, status, atau rentang tanggal." : "Pesanan orang tua akan muncul di sini."}
            action={filtered ? <Button variant="secondary" onClick={resetAll}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<AdminOrder>
              caption="Daftar pesanan"
              rows={d.data}
              rowKey={(o) => o.id}
              columns={[
                {
                  key: "c",
                  header: "Kode",
                  cell: (o) => (
                    <div className="min-w-0">
                      <Link href={`/admin/transactions/orders/${o.id}`} className="tt-link-quiet break-all">
                        {o.order_code}
                      </Link>
                      {o.parent?.name ? <p className="text-xs text-muted md:hidden">{o.parent.name}</p> : null}
                    </div>
                  ),
                },
                { key: "p", header: "Orang tua", cell: (o) => o.parent?.name ?? "–", hideOnMobile: true },
                { key: "t", header: "Jenis", cell: (o) => ORDER_TYPE_LABELS[o.type] ?? o.type },
                { key: "a", header: "Total", align: "right", cell: (o) => formatIDR(o.total_amount) },
                { key: "s", header: "Status", cell: (o) => <StatusBadge domain="payment" value={o.status} /> },
                { key: "d", header: "Dibuat", cell: (o) => formatDateTime(o.created_at), hideOnMobile: true },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (o) => (
                    <LinkButton href={`/admin/transactions/orders/${o.id}`} variant="ghost" size="sm">
                      <span>
                        Detail<SrOnly>{o.order_code}</SrOnly>
                      </span>
                    </LinkButton>
                  ),
                },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
    </>
  );
}

function RefundsTab() {
  const toast = useToast();
  const confirm = useConfirm();
  const [status, setStatus] = useState("REQUESTED");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.refunds({ status, page, page_size: pageSize }, s), [status, page, pageSize]);
  const recovering = usePageRecovery(state.data, setPage, state.error);
  return (
    <>
      <FilterToolbar
        label="Filter pengembalian dana"
        active={status ? [{ key: "status", label: optionLabel("Status", REFUND_STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []}
        onReset={() => {
          setStatus("");
          setPage(1);
        }}
      >
        <SelectField label="Status" value={status} placeholder="Semua status" options={REFUND_STATUS_OPTIONS} className="w-full sm:w-52" onChange={(e) => { setStatus(e.target.value); setPage(1); }} />
      </FilterToolbar>
      <AsyncView state={state} isEmpty={(d) => d.data.length === 0} empty={recovering ? <LoadingState rows={3} /> : <EmptyState icon="undo" title="Tidak ada pengembalian dana" description={status === "REQUESTED" ? "Tidak ada pengajuan pengembalian dana yang menunggu." : status ? "Tidak ada pengembalian dana dengan status ini." : "Pengajuan pengembalian dana dari orang tua akan muncul di sini."} />}>
        {(d) => (
          <>
            <DataTable<Refund>
              caption="Daftar pengembalian dana"
              rows={d.data}
              rowKey={(r) => r.id}
              columns={[
                {
                  key: "o",
                  header: "Pesanan",
                  cell: (r) => (
                    <Link href={`/admin/transactions/orders/${r.order_id}`} className="tt-link-quiet">
                      {r.order_code ?? "Lihat pesanan"}
                    </Link>
                  ),
                },
                { key: "a", header: "Jumlah", align: "right", cell: (r) => formatIDR(r.amount) },
                { key: "r", header: "Alasan", cell: (r) => r.reason || "–", hideOnMobile: true },
                {
                  key: "s",
                  header: "Status",
                  cell: (r) => (
                    <div>
                      <StatusBadge domain="refund" value={r.status} />
                      {r.review_note ? <p className="mt-1 text-xs text-muted">Catatan: {r.review_note}</p> : null}
                    </div>
                  ),
                },
                { key: "d", header: "Diajukan", cell: (r) => formatDateTime(r.created_at), hideOnMobile: true },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (r) =>
                    r.status === "REQUESTED" ? (
                      <div className="flex flex-wrap gap-1">
                        <Button
                          size="sm"
                          onClick={() =>
                            confirm.open({
                              title: `Setujui pengembalian dana ${formatIDR(r.amount)}?`,
                              description: (
                                <div className="space-y-2">
                                  <p>Menyetujui di sini tidak mengirim dana secara otomatis.</p>
                                  <p>
                                    Setelah disetujui, Admin wajib menjalankan pengembalian dana melalui <strong>dashboard Midtrans</strong>. Status pengembalian dana baru menjadi
                                    &quot;Selesai&quot; setelah Midtrans mengonfirmasi pengembalian dana tersebut.
                                  </p>
                                </div>
                              ),
                              confirmLabel: "Setujui pengembalian dana",
                              onConfirm: async () => {
                                await adminApi.approveRefund(r.id);
                                toast.success("Pengembalian dana disetujui. Lanjutkan proses pengembalian dana di dashboard Midtrans.");
                                state.reload();
                              },
                            })
                          }
                        >
                          Setujui<SrOnly>pengembalian dana {r.order_code}</SrOnly>
                        </Button>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() =>
                            confirm.open({
                              title: "Tolak pengembalian dana?",
                              description: "Orang tua akan menerima alasan penolakan.",
                              confirmLabel: "Tolak pengembalian dana",
                              destructive: true,
                              reason: { label: "Alasan penolakan" },
                              onConfirm: async (reason) => {
                                await adminApi.rejectRefund(r.id, reason);
                                toast.success("Pengembalian dana ditolak.");
                                state.reload();
                              },
                            })
                          }
                        >
                          Tolak<SrOnly>pengembalian dana {r.order_code}</SrOnly>
                        </Button>
                      </div>
                    ) : (
                      <span className="text-muted">–</span>
                    ),
                },
              ]}
            />
            <ListPager meta={d.meta} count={d.data.length} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
      {confirm.element}
    </>
  );
}

function PayoutsTab() {
  const toast = useToast();
  const confirm = useConfirm();
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.payouts({ page, page_size: pageSize }, s), [page, pageSize]);
  const recovering = usePageRecovery(state.data, setPage, state.error);
  const [creating, setCreating] = useState(false);
  const [teacherId, setTeacherId] = useState("");
  const [teacherError, setTeacherError] = useState<string>();
  const teachers = useApi((s) => (creating ? adminApi.teachers({ verification_status: "VERIFIED", page_size: 100 }, s) : Promise.resolve(null)), [creating]);

  const submitPayout = async () => {
    if (!teacherId) {
      setTeacherError("Pilih guru terlebih dahulu.");
      return false;
    }
    const p = await adminApi.createPayout(teacherId);
    toast.success(p?.amount !== undefined ? `Pencairan ${formatIDR(p.amount)} dibuat.` : "Pencairan dibuat.");
    state.reload();
    return true;
  };

  return (
    <>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <div className="flex min-w-0 flex-1 flex-wrap items-center gap-2 text-sm text-muted">
          <SimulatedPayoutLabel />
          <span>Pencairan di platform ini adalah simulasi. Tidak ada dana yang benar-benar ditransfer.</span>
        </div>
        <Button
          icon="plus"
          onClick={() => {
            setTeacherId("");
            setTeacherError(undefined);
            setCreating(true);
          }}
        >
          Buat Pencairan
        </Button>
      </div>
      <AsyncView state={state} isEmpty={(d) => d.data.length === 0} empty={recovering ? <LoadingState rows={3} /> : <EmptyState icon="wallet" title="Belum ada pencairan" description="Pilih “Buat Pencairan” untuk menggabungkan komisi guru yang berstatus Diperoleh (simulasi)." />}>
        {(d) => (
          <>
            <DataTable<Payout>
              caption="Daftar pencairan"
              rows={d.data}
              rowKey={(p) => p.id}
              columns={[
                { key: "t", header: "Guru", cell: (p) => <span className="font-semibold">{p.teacher_name ?? p.teacher?.name ?? "–"}</span> },
                { key: "a", header: "Jumlah", align: "right", cell: (p) => formatIDR(p.amount) },
                {
                  key: "s",
                  header: "Status",
                  cell: (p) => (
                    <div className="flex flex-wrap items-center gap-1">
                      <StatusBadge domain="payout" value={p.status} />
                      {p.simulated !== false ? <SimulatedPayoutLabel /> : null}
                    </div>
                  ),
                },
                { key: "n", header: "Catatan", cell: (p) => p.note || "–", hideOnMobile: true },
                { key: "d", header: "Dibuat", cell: (p) => formatDateTime(p.created_at), hideOnMobile: true },
                { key: "pr", header: "Diproses", cell: (p) => formatDateTime(p.processed_at), hideOnMobile: true },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (p) =>
                    p.status === "PENDING" ? (
                      <div className="flex flex-wrap gap-1">
                        <Button
                          size="sm"
                          onClick={() =>
                            confirm.open({
                              title: "Tandai pencairan diproses?",
                              description: (
                                <div className="space-y-2">
                                  <SimulatedPayoutLabel />
                                  <p className="font-semibold">{PAYOUT_SIMULATION_LABEL}</p>
                                  <p>Status pencairan {formatIDR(p.amount)} untuk {p.teacher_name ?? "guru ini"} akan menjadi &quot;Diproses (Simulasi)&quot;.</p>
                                </div>
                              ),
                              confirmLabel: "Tandai diproses (simulasi)",
                              onConfirm: async () => {
                                await adminApi.markPayoutProcessed(p.id);
                                toast.success(`Pencairan ditandai diproses. ${PAYOUT_SIMULATION_LABEL}.`);
                                state.reload();
                              },
                            })
                          }
                        >
                          <span title={PAYOUT_SIMULATION_LABEL}>Tandai diproses</span>
                          <SrOnly>— {PAYOUT_SIMULATION_LABEL}</SrOnly>
                        </Button>
                        <Button
                          size="sm"
                          variant="destructive"
                          onClick={() =>
                            confirm.open({
                              title: "Tolak pencairan?",
                              description: "Komisi dalam pencairan ini akan dilepas kembali ke saldo guru.",
                              confirmLabel: "Tolak pencairan",
                              destructive: true,
                              reason: { label: "Alasan penolakan" },
                              onConfirm: async (reason) => {
                                await adminApi.rejectPayout(p.id, reason);
                                toast.success("Pencairan ditolak.");
                                state.reload();
                              },
                            })
                          }
                        >
                          Tolak<SrOnly>pencairan {p.teacher_name}</SrOnly>
                        </Button>
                      </div>
                    ) : (
                      <span className="text-muted">–</span>
                    ),
                },
              ]}
            />
            <ListPager meta={d.meta} count={d.data.length} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
      <FormDialog
        open={creating}
        onClose={() => setCreating(false)}
        title="Buat pencairan"
        description="Semua komisi berstatus Diperoleh milik guru akan digabung menjadi satu pencairan menunggu proses."
        submitLabel="Buat pencairan"
        wide={false}
        onSubmit={submitPayout}
      >
        {teachers.data === undefined && !teachers.error ? (
          <p className="text-sm text-muted" aria-live="polite">
            Memuat daftar guru…
          </p>
        ) : teachers.error ? (
          <div className="space-y-2">
            <p role="alert" className="text-sm text-error">
              Gagal memuat daftar guru.
            </p>
            <Button size="sm" variant="secondary" onClick={teachers.reload}>
              Coba Lagi
            </Button>
          </div>
        ) : (
          <SelectField
            label="Guru terverifikasi"
            required
            value={teacherId}
            error={teacherError}
            placeholder={teachers.data?.data.length ? "Pilih guru" : "Belum ada guru terverifikasi"}
            options={(teachers.data?.data ?? []).map((t) => ({ value: t.user_id, label: t.email ? `${t.name} (${t.email})` : t.name }))}
            onChange={(e) => {
              setTeacherId(e.target.value);
              setTeacherError(undefined);
            }}
          />
        )}
      </FormDialog>
      {confirm.element}
    </>
  );
}

export default function AdminTransactionsPage() {
  const [tab, setTab] = useState<Tab>("orders");
  return (
    <>
      <PageHeader title="Transaksi" description="Pesanan orang tua, pengajuan pengembalian dana, dan pencairan guru. Status pembayaran hanya berubah setelah verifikasi Midtrans di server." />
      <Tabs
        id="transaction-kind"
        label="Jenis transaksi"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: "orders", label: "Pesanan" },
          { value: "refunds", label: "Pengembalian Dana" },
          { value: "payouts", label: "Pencairan" },
        ]}
      />
      <TabPanel tabsId="transaction-kind" value={tab}>
        {tab === "orders" ? <OrdersTab /> : tab === "refunds" ? <RefundsTab /> : <PayoutsTab />}
      </TabPanel>
    </>
  );
}
