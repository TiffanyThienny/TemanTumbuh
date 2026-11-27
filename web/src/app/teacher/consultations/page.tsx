"use client";

import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import type { Booking } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { FilterToolbar, optionLabel } from "@/components/ui/filter-toolbar";
import { Button } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { SelectField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { ServicesPanel } from "@/components/teacher/services-panel";
import { BookingDetailDialog } from "@/components/teacher/booking-drawer";
import { SrOnly } from "@/components/ui/sr-only";

type Tab = "upcoming" | "past" | "cancelled" | "services";

const BOOKING_STATUS_OPTIONS = statusOptions("booking");

function BookingsTable({ tab }: { tab: Exclude<Tab, "services"> }) {
  const [page, setPage] = useState(1);
  const [status, setStatus] = useState("");
  const [selected, setSelected] = useState<Booking | null>(null);
  const query =
    tab === "cancelled"
      ? { status: "CANCELLED", page, page_size: 20 }
      : { scope: tab, status: status || undefined, page, page_size: 20 };
  const state = useApi((s) => teacherApi.bookings(query, s), [tab, status, page]);
  const clearStatus = () => {
    setStatus("");
    setPage(1);
  };

  return (
    <>
      {tab !== "cancelled" ? (
        <FilterToolbar
          label="Filter konsultasi"
          active={status ? [{ key: "status", label: optionLabel("Status", BOOKING_STATUS_OPTIONS, status), onClear: clearStatus }] : []}
          onReset={clearStatus}
        >
          <SelectField
            label="Status"
            value={status}
            placeholder="Semua status"
            options={BOOKING_STATUS_OPTIONS}
            className="w-full sm:w-64"
            onChange={(e) => {
              setStatus(e.target.value);
              setPage(1);
            }}
          />
        </FilterToolbar>
      ) : null}
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="calendar"
            title={status ? "Konsultasi tidak ditemukan" : tab === "cancelled" ? "Belum ada konsultasi yang dibatalkan" : "Belum ada konsultasi"}
            description={status ? "Tidak ada konsultasi dengan status ini." : "Konsultasi yang dipesan orang tua akan muncul di sini."}
            action={
              status ? (
                <Button variant="secondary" onClick={clearStatus}>
                  Reset filter
                </Button>
              ) : undefined
            }
          />
        }
      >
        {(d) => (
          <>
            <DataTable<Booking>
              caption="Daftar konsultasi"
              rows={d.data}
              rowKey={(b) => b.id}
              columns={[
                { key: "p", header: "Orang tua", cell: (b) => <span className="font-semibold break-words">{b.parent.name}</span> },
                { key: "t", header: "Jadwal", cell: (b) => formatDateTime(b.start_at) },
                { key: "s", header: "Layanan", cell: (b) => b.service.title },
                { key: "n", header: "Topik", cell: (b) => <span className="line-clamp-1 max-w-56">{b.topic_note || "–"}</span>, hideOnMobile: true },
                { key: "st", header: "Status", cell: (b) => <StatusBadge domain="booking" value={b.status} /> },
                {
                  key: "a",
                  header: "Aksi",
                  cell: (b) => (
                    <Button size="sm" variant="ghost" onClick={() => setSelected(b)}>
                      Detail<SrOnly>konsultasi {b.parent.name}</SrOnly>
                    </Button>
                  ),
                },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} />
          </>
        )}
      </AsyncView>
      {selected ? <BookingDetailDialog key={selected.id} booking={selected} onClose={() => setSelected(null)} onChanged={state.reload} /> : null}
    </>
  );
}

export default function TeacherConsultationsPage() {
  const [tab, setTab] = useState<Tab>("upcoming");
  return (
    <>
      <PageHeader title="Konsultasi" description="Konfirmasi, jalankan, dan selesaikan konsultasi dengan orang tua, serta kelola layanan yang kamu tawarkan." />
      <Tabs
        id="consultation-section"
        label="Bagian konsultasi"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: "upcoming", label: "Mendatang" },
          { value: "past", label: "Selesai" },
          { value: "cancelled", label: "Dibatalkan" },
          { value: "services", label: "Layanan" },
        ]}
      />
      <TabPanel tabsId="consultation-section" value={tab}>
        {tab === "services" ? <ServicesPanel /> : <BookingsTable key={tab} tab={tab} />}
      </TabPanel>
    </>
  );
}
