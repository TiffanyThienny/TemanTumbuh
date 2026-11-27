"use client";

import Link from "next/link";
import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { useDebounced } from "@/lib/hooks/use-debounced";
import type { AdminTeacher, VerificationStatus } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { SearchField } from "@/components/ui/field";
import { FilterToolbar } from "@/components/ui/filter-toolbar";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { SrOnly } from "@/components/ui/sr-only";

const TABS: { value: VerificationStatus; label: string }[] = [
  { value: "PENDING", label: "Menunggu Verifikasi" },
  { value: "VERIFIED", label: "Terverifikasi" },
  { value: "REJECTED", label: "Ditolak" },
];

export default function AdminTeachersPage() {
  const [tab, setTab] = useState<VerificationStatus>("PENDING");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(1);
  const dq = useDebounced(q, 350);
  const clearSearch = () => {
    setQ("");
    setPage(1);
  };
  const state = useApi((s) => adminApi.teachers({ verification_status: tab, q: dq, page, page_size: 20 }, s), [tab, dq, page]);

  return (
    <>
      <PageHeader title="Guru" description="Tinjau dan verifikasi guru. Hanya guru terverifikasi yang dapat mengajukan materi dan membuka layanan konsultasi." />
      <Tabs id="verification-status" label="Status verifikasi" tabs={TABS} value={tab} onChange={(v) => { setTab(v); setPage(1); }} />
      <TabPanel tabsId="verification-status" value={tab}>
      <FilterToolbar
        label="Filter guru"
        active={q.trim() ? [{ key: "q", label: `Pencarian: "${q.trim()}"`, onClear: clearSearch }] : []}
        onReset={clearSearch}
      >
        <SearchField label="Cari nama atau email" value={q} className="w-full sm:w-72" onValueChange={(v) => { setQ(v); setPage(1); }} />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          dq ? (
            <EmptyState icon="shield" title="Guru tidak ditemukan" description="Coba kata kunci lain." action={<Button variant="secondary" onClick={clearSearch}>Reset filter</Button>} />
          ) : (
            <EmptyState
              icon="shield"
              title={tab === "PENDING" ? "Tidak ada verifikasi tertunda" : "Belum ada guru di daftar ini"}
              description={tab === "PENDING" ? "Semua pengajuan verifikasi sudah ditinjau." : "Guru dengan status verifikasi ini akan muncul di sini."}
            />
          )
        }
      >
        {(d) => (
          <>
            <DataTable<AdminTeacher>
              caption="Daftar guru"
              rows={d.data}
              rowKey={(t) => t.user_id}
              columns={[
                {
                  key: "n",
                  header: "Nama",
                  cell: (t) => (
                    <div>
                      <Link href={`/admin/teachers/${t.user_id}`} className="tt-link-quiet">
                        {t.name}
                      </Link>
                      {t.email ? <p className="text-xs break-all text-muted">{t.email}</p> : null}
                    </div>
                  ),
                },
                { key: "x", header: "Keahlian", cell: (t) => t.expertise?.join(", ") || "–" },
                { key: "s", header: "Status", cell: (t) => <StatusBadge domain="verification" value={t.verification_status} /> },
                { key: "v", header: "Diverifikasi", cell: (t) => formatDate(t.verified_at), hideOnMobile: true },
                {
                  key: "a",
                  header: "Aksi",
                  cell: (t) => (
                    <LinkButton href={`/admin/teachers/${t.user_id}`} variant="ghost" size="sm">
                      <span>
                        {tab === "PENDING" ? "Tinjau" : "Detail"}
                        <SrOnly>{t.name}</SrOnly>
                      </span>
                    </LinkButton>
                  ),
                },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} />
          </>
        )}
      </AsyncView>
      </TabPanel>
    </>
  );
}
