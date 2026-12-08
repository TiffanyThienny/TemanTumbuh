"use client";

import Link from "next/link";
import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { useDebounced } from "@/lib/hooks/use-debounced";
import type { Material } from "@/lib/api/types";
import { formatDate, formatIDR } from "@/lib/format";
import { MATERIAL_TYPE_LABELS, categoryWithType, statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { SearchField, SelectField } from "@/components/ui/field";
import { SearchableSelect } from "@/components/ui/searchable-select";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { useTeacherOptions } from "@/components/admin/common";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { SrOnly } from "@/components/ui/sr-only";

const STATUS_OPTIONS = statusOptions("material");

export default function AdminMaterialsPage() {
  const [status, setStatus] = useState("");
  const [teacher, setTeacher] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const dq = useDebounced(q, 350);
  // Without a status filter the backend lists PENDING first (review queue).
  const state = useApi((s) => adminApi.materials({ status, q: dq, teacher_id: teacher, page, page_size: pageSize }, s), [status, dq, teacher, page, pageSize]);
  const teachers = useTeacherOptions();

  const reset = () => {
    setQ("");
    setStatus("");
    setTeacher("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    ...(q.trim() ? [{ key: "q", label: `Pencarian: "${q.trim()}"`, onClear: () => { setQ(""); setPage(1); } }] : []),
    ...(status ? [{ key: "status", label: optionLabel("Status", STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []),
    ...(teacher ? [{ key: "teacher", label: optionLabel("Guru", teachers.options, teacher), onClear: () => { setTeacher(""); setPage(1); } }] : []),
  ];
  const filtered = active.length > 0;

  return (
    <>
      <PageHeader title="Materi" description="Antrean review materi guru. Tanpa filter status, materi yang menunggu review tampil paling atas." />
      <FilterToolbar active={active} onReset={reset} label="Filter materi">
        <SearchField label="Cari judul" value={q} className="w-full sm:w-72" onValueChange={(v) => { setQ(v); setPage(1); }} />
        <SelectField label="Status" value={status} placeholder="Semua (menunggu review dulu)" options={STATUS_OPTIONS} className="w-full sm:w-64" onChange={(e) => { setStatus(e.target.value); setPage(1); }} />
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
            icon="book"
            title={filtered ? "Materi tidak ditemukan" : "Belum ada materi"}
            description={status === "PENDING" && active.length === 1 ? "Tidak ada materi yang menunggu review." : filtered ? "Coba ubah kata kunci atau filter." : "Materi yang dibuat guru akan muncul di sini."}
            action={filtered ? <Button variant="secondary" onClick={reset}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<Material>
              caption="Daftar materi"
              rows={d.data}
              rowKey={(m) => m.id}
              columns={[
                {
                  key: "t",
                  header: "Judul",
                  cell: (m) => (
                    <div>
                      <Link href={`/admin/materials/${m.id}`} className="tt-link-quiet">
                        {m.title}
                      </Link>
                      {m.featured ? (
                        <span className="ml-2">
                          <Badge tone="info">Unggulan</Badge>
                        </span>
                      ) : null}
                    </div>
                  ),
                },
                { key: "g", header: "Guru", cell: (m) => m.teacher?.name ?? "–" },
                { key: "c", header: "Kategori", cell: (m) => categoryWithType(m.category?.name, MATERIAL_TYPE_LABELS[m.material_type] ?? m.material_type), hideOnMobile: true },
                { key: "p", header: "Harga", align: "right", cell: (m) => formatIDR(m.price) },
                { key: "s", header: "Status", cell: (m) => <StatusBadge domain="material" value={m.status} /> },
                { key: "u", header: "Diperbarui", cell: (m) => formatDate(m.updated_at), hideOnMobile: true },
                {
                  key: "a",
                  header: "Aksi",
                  cell: (m) => (
                    <LinkButton href={`/admin/materials/${m.id}`} variant="ghost" size="sm">
                      <span>
                        {m.status === "PENDING" ? "Review" : "Detail"}
                        <SrOnly>{m.title}</SrOnly>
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
