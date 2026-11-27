"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { useDebounced } from "@/lib/hooks/use-debounced";
import type { AuditLog } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { SearchField } from "@/components/ui/field";
import { FilterToolbar } from "@/components/ui/filter-toolbar";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { JsonDetails } from "@/components/admin/common";

export default function AdminAuditLogsPage() {
  const [action, setAction] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const da = useDebounced(action.trim(), 350);
  const clear = () => {
    setAction("");
    setPage(1);
  };
  const state = useApi((s) => adminApi.auditLogs({ action: da, page, page_size: pageSize }, s), [da, page, pageSize]);

  return (
    <>
      <PageHeader title="Log Audit" description="Jejak setiap tindakan admin di platform." />
      <FilterToolbar
        label="Filter log audit"
        active={action.trim() ? [{ key: "action", label: `Aksi: "${action.trim()}"`, onClear: clear }] : []}
        onReset={clear}
      >
        <SearchField label="Filter aksi" value={action} placeholder="Mis. MATERIAL_APPROVE" className="w-full sm:w-72" onValueChange={(v) => { setAction(v); setPage(1); }} />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="history"
            title={da ? "Log tidak ditemukan" : "Belum ada log audit"}
            description={da ? "Coba nama aksi lain." : "Setiap tindakan admin akan tercatat di sini."}
            action={da ? <Button variant="secondary" onClick={clear}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<AuditLog>
              caption="Log audit"
              rows={d.data}
              rowKey={(l) => l.id}
              columns={[
                { key: "w", header: "Waktu", cell: (l) => formatDateTime(l.created_at) },
                { key: "u", header: "Pelaku", cell: (l) => l.actor_name ?? l.actor_id ?? "Sistem" },
                { key: "a", header: "Aksi", cell: (l) => <code className="text-xs">{l.action}</code> },
                {
                  key: "t",
                  header: "Target",
                  cell: (l) =>
                    l.target_type ? (
                      <span className="text-sm">
                        {l.target_type}
                        {l.target_id ? <code className="ml-1 text-xs text-muted">{l.target_id}</code> : null}
                      </span>
                    ) : (
                      "–"
                    ),
                  hideOnMobile: true,
                },
                { key: "d", header: "Detail", cell: (l) => <JsonDetails value={l.details} />, hideOnMobile: true },
              ]}
            />
            <Pagination meta={d.meta} onPage={setPage} onPageSize={(n) => { setPageSize(n); setPage(1); }} />
          </>
        )}
      </AsyncView>
    </>
  );
}
