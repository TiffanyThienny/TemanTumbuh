"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import type { Booking, BookingStatus, Service } from "@/lib/api/types";
import { formatDateTime, formatIDR } from "@/lib/format";
import { statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { SearchableSelect } from "@/components/ui/searchable-select";
import { Button } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { SelectField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { ActiveBadge, useTeacherOptions } from "@/components/admin/common";
import { SrOnly } from "@/components/ui/sr-only";

const BOOKING_STATUS_OPTIONS = statusOptions("booking");

const CANCELLABLE: BookingStatus[] = ["PENDING_PAYMENT", "WAITING_CONFIRMATION", "CONFIRMED"];

type AdminService = Service & { teacher?: { id: string; name: string } };

function BookingsTab() {
  const toast = useToast();
  const confirm = useConfirm();
  const [status, setStatus] = useState("");
  const [teacher, setTeacher] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.bookings({ status, teacher_id: teacher, page, page_size: pageSize }, s), [status, teacher, page, pageSize]);
  const teachers = useTeacherOptions();
  const reset = () => {
    setStatus("");
    setTeacher("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    ...(status ? [{ key: "status", label: optionLabel("Status", BOOKING_STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []),
    ...(teacher ? [{ key: "teacher", label: optionLabel("Guru", teachers.options, teacher), onClear: () => { setTeacher(""); setPage(1); } }] : []),
  ];
  const filtered = active.length > 0;
  return (
    <>
      <FilterToolbar active={active} onReset={reset} label="Filter booking">
        <SelectField label="Status" value={status} placeholder="Semua status" options={BOOKING_STATUS_OPTIONS} className="w-full sm:w-60" onChange={(e) => { setStatus(e.target.value); setPage(1); }} />
        <SearchableSelect
          label="Guru"
          value={teacher}
          options={teachers.options}
          placeholder={teachers.loading ? "Memuat guru…" : "Semua guru"}
          disabled={teachers.loading}
          hint={teachers.hint}
          clearable
          className="w-full sm:w-64"
          onChange={(v) => { setTeacher(v); setPage(1); }}
        />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="chat"
            title={filtered ? "Booking tidak ditemukan" : "Belum ada booking"}
            description={filtered ? "Tidak ada booking yang cocok dengan filter ini." : "Booking konsultasi orang tua akan muncul di sini."}
            action={filtered ? <Button variant="secondary" onClick={reset}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<Booking>
              caption="Daftar booking konsultasi"
              rows={d.data}
              rowKey={(b) => b.id}
              columns={[
                { key: "w", header: "Jadwal", cell: (b) => formatDateTime(b.start_at) },
                { key: "sv", header: "Layanan", cell: (b) => b.service?.title ?? "–", hideOnMobile: true },
                { key: "t", header: "Guru", cell: (b) => b.teacher?.name ?? "–" },
                { key: "p", header: "Orang tua", cell: (b) => b.parent?.name ?? "–" },
                {
                  key: "s",
                  header: "Status",
                  cell: (b) => (
                    <div>
                      <StatusBadge domain="booking" value={b.status} />
                      {b.cancel_reason ? <p className="mt-1 text-xs text-muted">Alasan: {b.cancel_reason}</p> : null}
                    </div>
                  ),
                },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (b) =>
                    CANCELLABLE.includes(b.status) ? (
                      <Button
                        size="sm"
                        variant="destructive"
                        onClick={() =>
                          confirm.open({
                            title: "Batalkan booking?",
                            description: `Booking ${b.parent?.name ?? ""} dengan ${b.teacher?.name ?? "guru"} pada ${formatDateTime(b.start_at)} akan dibatalkan. Jika sudah dibayar, pengajuan pengembalian dana dibuat otomatis.`,
                            confirmLabel: "Batalkan booking",
                            destructive: true,
                            reason: { label: "Alasan pembatalan" },
                            onConfirm: async (reason) => {
                              await adminApi.cancelBooking(b.id, reason);
                              toast.success("Booking dibatalkan.");
                              state.reload();
                            },
                          })
                        }
                      >
                        Batalkan<SrOnly>booking {formatDateTime(b.start_at)}</SrOnly>
                      </Button>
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
      {confirm.element}
    </>
  );
}

function ServicesTab() {
  const toast = useToast();
  const confirm = useConfirm();
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.services({ page, page_size: pageSize }, s), [page, pageSize]);
  return (
    <>
      <AsyncView state={state} isEmpty={(d) => d.data.length === 0} empty={<EmptyState icon="chat" title="Belum ada layanan konsultasi" description="Layanan yang dibuat guru terverifikasi akan muncul di sini." />}>
        {(d) => (
          <>
            <DataTable<AdminService>
              caption="Daftar layanan konsultasi"
              rows={d.data}
              rowKey={(s) => s.id}
              columns={[
                { key: "t", header: "Layanan", cell: (s) => <span className="font-semibold">{s.title}</span> },
                { key: "g", header: "Guru", cell: (s) => s.teacher_name ?? s.teacher?.name ?? "–" },
                { key: "d", header: "Durasi", align: "right", cell: (s) => `${s.duration_minutes} menit`, hideOnMobile: true },
                { key: "p", header: "Harga", align: "right", cell: (s) => formatIDR(s.price) },
                {
                  key: "s",
                  header: "Status",
                  cell: (s) =>
                    s.is_suspended ? (
                      <Badge tone="error" icon="block">
                        Ditangguhkan
                      </Badge>
                    ) : (
                      <ActiveBadge active={s.is_active} />
                    ),
                },
                {
                  key: "x",
                  header: "Aksi",
                  cell: (s) =>
                    s.is_suspended ? (
                      <Button
                        size="sm"
                        variant="secondary"
                        onClick={() =>
                          confirm.open({
                            title: "Aktifkan kembali layanan?",
                            description: `Layanan "${s.title}" dapat dipesan lagi jika guru mengaktifkannya.`,
                            confirmLabel: "Aktifkan",
                            onConfirm: async () => {
                              await adminApi.activateService(s.id);
                              toast.success("Layanan diaktifkan kembali.");
                              state.reload();
                            },
                          })
                        }
                      >
                        Aktifkan<SrOnly>{s.title}</SrOnly>
                      </Button>
                    ) : (
                      <Button
                        size="sm"
                        variant="destructive"
                        onClick={() =>
                          confirm.open({
                            title: "Tangguhkan layanan?",
                            description: `Layanan "${s.title}" tidak dapat dipesan orang tua sampai diaktifkan kembali oleh admin.`,
                            confirmLabel: "Tangguhkan",
                            destructive: true,
                            onConfirm: async () => {
                              await adminApi.suspendService(s.id);
                              toast.success("Layanan ditangguhkan.");
                              state.reload();
                            },
                          })
                        }
                      >
                        Tangguhkan<SrOnly>{s.title}</SrOnly>
                      </Button>
                    ),
                },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
      {confirm.element}
    </>
  );
}

export default function AdminConsultationsPage() {
  const [tab, setTab] = useState<"bookings" | "services">("bookings");
  return (
    <>
      <PageHeader title="Konsultasi" description="Pantau booking konsultasi lintas guru dan tangguhkan layanan bila perlu. Pembatalan booking berbayar membuat pengajuan pengembalian dana otomatis." />
      <Tabs
        id="consultation-oversight"
        label="Konsultasi"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: "bookings", label: "Booking" },
          { value: "services", label: "Layanan" },
        ]}
      />
      <TabPanel tabsId="consultation-oversight" value={tab}>
        {tab === "bookings" ? <BookingsTab /> : <ServicesTab />}
      </TabPanel>
    </>
  );
}
