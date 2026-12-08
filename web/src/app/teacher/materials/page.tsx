"use client";

import Link from "next/link";
import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import type { Material } from "@/lib/api/types";
import { formatDate, formatIDR, formatNumber } from "@/lib/format";
import { MATERIAL_TYPE_LABELS, categoryWithType, statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { SearchField, SelectField } from "@/components/ui/field";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { useDebounced } from "@/lib/hooks/use-debounced";
import { SrOnly } from "@/components/ui/sr-only";

const STATUS_OPTIONS = statusOptions("material");

export default function TeacherMaterialsPage() {
  const [status, setStatus] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const dq = useDebounced(q, 350);
  const state = useApi((s) => teacherApi.materials({ status, q: dq, page, page_size: pageSize }, s), [status, dq, page, pageSize]);
  const reset = () => {
    setQ("");
    setStatus("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    ...(q.trim() ? [{ key: "q", label: `Pencarian: "${q.trim()}"`, onClear: () => { setQ(""); setPage(1); } }] : []),
    ...(status ? [{ key: "status", label: optionLabel("Status", STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []),
  ];
  const filtered = active.length > 0;

  return (
    <>
      <PageHeader
        title="Materi"
        description="Kelola materi, unggah file, dan ajukan review ke admin. Materi tayang di marketplace setelah disetujui."
        actions={
          <LinkButton href="/teacher/materials/create" icon="plus">
            Buat Materi
          </LinkButton>
        }
      />
      <FilterToolbar active={active} onReset={reset} label="Filter materi">
        <SearchField
          label="Cari judul"
          value={q}
          className="w-full sm:w-72"
          onValueChange={(v) => {
            setQ(v);
            setPage(1);
          }}
        />
        <SelectField
          label="Status"
          value={status}
          placeholder="Semua status"
          options={STATUS_OPTIONS}
          className="w-full sm:w-56"
          onChange={(e) => {
            setStatus(e.target.value);
            setPage(1);
          }}
        />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="book"
            title={filtered ? "Materi tidak ditemukan" : "Belum ada materi"}
            description={filtered ? "Coba ubah pencarian atau filter." : "Buat materi pertama kamu, lalu ajukan review ke admin."}
            action={
              filtered ? (
                <Button variant="secondary" onClick={reset}>
                  Reset filter
                </Button>
              ) : (
                <LinkButton href="/teacher/materials/create" icon="plus">
                  Buat Materi
                </LinkButton>
              )
            }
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
                  key: "title",
                  header: "Judul",
                  cell: (m) => (
                    <div className="min-w-0">
                      <Link href={`/teacher/materials/${m.id}`} className="tt-link-quiet break-words">
                        {m.title}
                      </Link>
                      {m.status === "REJECTED" && m.rejection_reason ? <p className="text-xs text-error">Alasan ditolak: {m.rejection_reason}</p> : null}
                    </div>
                  ),
                },
                { key: "cat", header: "Kategori", cell: (m) => categoryWithType(m.category?.name, MATERIAL_TYPE_LABELS[m.material_type] ?? m.material_type), hideOnMobile: true },
                { key: "price", header: "Harga", align: "right", cell: (m) => formatIDR(m.price) },
                { key: "status", header: "Status", cell: (m) => <StatusBadge domain="material" value={m.status} /> },
                { key: "sales", header: "Penjualan", align: "right", cell: (m) => formatNumber(m.sales_count) },
                { key: "updated", header: "Diperbarui", cell: (m) => formatDate(m.updated_at), hideOnMobile: true },
                {
                  key: "act",
                  header: "Aksi",
                  cell: (m) => (
                    <LinkButton href={`/teacher/materials/${m.id}`} variant="ghost" size="sm">
                      <span>
                        Kelola<SrOnly>{m.title}</SrOnly>
                      </span>
                    </LinkButton>
                  ),
                },
              ]}
            />
            <Pagination
              meta={d.meta}
              onPage={setPage}
              onPageSize={(n) => {
                setPageSize(n);
                setPage(1);
              }}
            />
          </>
        )}
      </AsyncView>
    </>
  );
}
