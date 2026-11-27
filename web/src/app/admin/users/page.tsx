"use client";

import Link from "next/link";
import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { useDebounced } from "@/lib/hooks/use-debounced";
import type { User } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import { ROLE_LABELS, statusOptions } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { SearchField, SelectField } from "@/components/ui/field";
import { FilterToolbar, optionLabel, type ActiveFilter } from "@/components/ui/filter-toolbar";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { SrOnly } from "@/components/ui/sr-only";

const ROLE_OPTIONS = Object.entries(ROLE_LABELS).map(([value, label]) => ({ value, label }));
const STATUS_OPTIONS = statusOptions("user");

export default function AdminUsersPage() {
  const [q, setQ] = useState("");
  const [role, setRole] = useState("");
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const dq = useDebounced(q, 350);
  const state = useApi((s) => adminApi.users({ q: dq, role, status, page, page_size: pageSize }, s), [dq, role, status, page, pageSize]);

  const reset = () => {
    setQ("");
    setRole("");
    setStatus("");
    setPage(1);
  };
  const active: ActiveFilter[] = [
    ...(q.trim() ? [{ key: "q", label: `Pencarian: "${q.trim()}"`, onClear: () => { setQ(""); setPage(1); } }] : []),
    ...(role ? [{ key: "role", label: optionLabel("Peran", ROLE_OPTIONS, role), onClear: () => { setRole(""); setPage(1); } }] : []),
    ...(status ? [{ key: "status", label: optionLabel("Status", STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []),
  ];
  const filtered = active.length > 0;

  return (
    <>
      <PageHeader title="Pengguna" description="Akun orang tua, guru, dan admin. Anak tidak memiliki akun; data belajar anak berada di bawah akun orang tua." />
      <FilterToolbar active={active} onReset={reset} label="Filter pengguna">
        <SearchField label="Cari nama atau email" value={q} className="w-full sm:w-72" onValueChange={(v) => { setQ(v); setPage(1); }} />
        <SelectField label="Peran" value={role} placeholder="Semua peran" options={ROLE_OPTIONS} className="w-full sm:w-48" onChange={(e) => { setRole(e.target.value); setPage(1); }} />
        <SelectField label="Status" value={status} placeholder="Semua status" options={STATUS_OPTIONS} className="w-full sm:w-48" onChange={(e) => { setStatus(e.target.value); setPage(1); }} />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="users"
            title={filtered ? "Pengguna tidak ditemukan" : "Belum ada pengguna"}
            description={filtered ? "Coba ubah kata kunci atau filter." : "Akun yang terdaftar akan muncul di sini."}
            action={filtered ? <Button variant="secondary" onClick={reset}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<User>
              caption="Daftar pengguna"
              rows={d.data}
              rowKey={(u) => u.id}
              columns={[
                {
                  key: "n",
                  header: "Nama",
                  cell: (u) => (
                    <div className="min-w-0">
                      <Link href={`/admin/users/${u.id}`} className="tt-link-quiet">
                        {u.name}
                      </Link>
                      <p className="text-xs break-all text-muted md:hidden">{u.email}</p>
                    </div>
                  ),
                },
                { key: "e", header: "Email", cell: (u) => <span className="break-all">{u.email}</span>, hideOnMobile: true },
                { key: "r", header: "Peran", cell: (u) => <Badge tone="neutral">{ROLE_LABELS[u.role] ?? u.role}</Badge> },
                { key: "s", header: "Status", cell: (u) => <StatusBadge domain="user" value={u.status} /> },
                { key: "c", header: "Terdaftar", cell: (u) => formatDate(u.created_at), hideOnMobile: true },
                {
                  key: "a",
                  header: "Aksi",
                  cell: (u) => (
                    <LinkButton href={`/admin/users/${u.id}`} variant="ghost" size="sm">
                      <span>
                        Detail<SrOnly>{u.name}</SrOnly>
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
