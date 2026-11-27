"use client";

import { useParams } from "next/navigation";
import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { OrderItem } from "@/lib/api/types";
import { formatDateTime, formatIDR } from "@/lib/format";
import { ORDER_TYPE_LABELS, statusMeta } from "@/lib/status";
import { AsyncView } from "@/components/ui/states";
import { Card, DefinitionList, PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/table";
import { useToast } from "@/components/ui/toast";

const SOURCE_LABEL: Record<string, string> = {
  // Values of payment_events.source in the backend.
  CREATE: "Transaksi Midtrans dibuat",
  WEBHOOK: "Notifikasi Midtrans (terverifikasi)",
  STATUS_CHECK: "Cek status (Status API)",
  CANCEL: "Pembatalan",
};

export default function AdminOrderDetailPage() {
  const { id } = useParams<{ id: string }>();
  const toast = useToast();
  const state = useApi((s) => adminApi.order(id, s), [id]);
  const [reconciling, setReconciling] = useState(false);

  const reconcile = async () => {
    setReconciling(true);
    try {
      const o = await adminApi.reconcileOrder(id);
      toast.success(o?.status ? `Status diperbarui: ${statusMeta("payment", o.status).label}.` : "Status pesanan sudah dicek ke Midtrans.");
      state.reload();
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setReconciling(false);
    }
  };

  return (
    <AsyncView state={state}>
      {(d) => {
        const o = d.order;
        return (
          <>
            <PageHeader
              title={`Pesanan ${o.order_code}`}
              badge={<StatusBadge domain="payment" value={o.status} />}
              description={`${ORDER_TYPE_LABELS[o.type] ?? o.type} · ${formatIDR(o.total_amount)}`}
              actions={
                <>
                  <LinkButton href="/admin/transactions" variant="secondary" icon="chevronLeft">
                    Kembali
                  </LinkButton>
                  <Button icon="refresh" loading={reconciling} onClick={reconcile}>
                    Cek status ke Midtrans
                  </Button>
                </>
              }
            />
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_380px]">
              <div className="min-w-0 space-y-4">
                <Card title="Ringkasan">
                  <DefinitionList
                    items={[
                      { label: "Kode pesanan", value: <code>{o.order_code}</code> },
                      { label: "Jenis", value: ORDER_TYPE_LABELS[o.type] ?? o.type },
                      { label: "Total", value: formatIDR(o.total_amount) },
                      { label: "Metode bayar", value: o.payment?.payment_type || "–" },
                      { label: "Lingkungan", value: o.payment ? (o.payment.is_production ? "Produksi" : <Badge tone="warning">Sandbox</Badge>) : "–" },
                      { label: "Dibuat", value: formatDateTime(o.created_at) },
                      { label: "Kedaluwarsa", value: formatDateTime(o.expires_at) },
                      { label: "Dibayar", value: formatDateTime(o.paid_at) },
                    ]}
                  />
                </Card>
                <Card title="Item">
                  <DataTable<OrderItem>
                    caption="Item pesanan"
                    rows={o.items ?? []}
                    rowKey={(it) => `${it.item_type}-${it.material_id ?? it.plan_id ?? it.booking_id ?? it.title}`}
                    columns={[
                      { key: "t", header: "Item", cell: (it) => it.title },
                      { key: "k", header: "Jenis", cell: (it) => ORDER_TYPE_LABELS[it.item_type] ?? it.item_type },
                      { key: "q", header: "Qty", align: "right", cell: (it) => it.quantity },
                      { key: "p", header: "Harga", align: "right", cell: (it) => formatIDR(it.unit_price) },
                    ]}
                  />
                </Card>
                <Card title="Pengembalian Dana">
                  {d.refunds?.length ? (
                    <ul className="divide-y divide-border">
                      {d.refunds.map((r) => (
                        <li key={r.id} className="space-y-1 py-2">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-semibold tabular-nums">{formatIDR(r.amount)}</span>
                            <StatusBadge domain="refund" value={r.status} />
                          </div>
                          {r.reason ? <p className="text-sm">Alasan: {r.reason}</p> : null}
                          {r.review_note ? <p className="text-sm">Catatan admin: {r.review_note}</p> : null}
                          <p className="text-xs text-muted">
                            Diajukan {formatDateTime(r.created_at)}
                            {r.reviewed_at ? ` · Ditinjau ${formatDateTime(r.reviewed_at)}` : ""}
                            {r.completed_at ? ` · Selesai ${formatDateTime(r.completed_at)}` : ""}
                          </p>
                        </li>
                      ))}
                    </ul>
                  ) : (
                    <p className="text-muted">Tidak ada pengembalian dana untuk pesanan ini.</p>
                  )}
                </Card>
              </div>
              <Card title="Riwayat pembayaran">
                {d.payment_events?.length ? (
                  <ol className="relative space-y-4 border-l-2 border-border pl-4">
                    {d.payment_events.map((ev, i) => (
                      <li key={`${ev.created_at}-${i}`}>
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="text-sm font-semibold">{ev.transaction_status ?? "–"}</p>
                          {ev.resulting_status ? <StatusBadge domain="payment" value={ev.resulting_status} /> : null}
                          {ev.applied ? null : <Badge tone="neutral">Tidak diterapkan</Badge>}
                        </div>
                        <p className="text-xs text-muted">
                          {SOURCE_LABEL[ev.source] ?? ev.source} · {formatDateTime(ev.created_at)}
                        </p>
                        <p className="text-xs text-muted">
                          Kode {ev.status_code ?? "–"}
                          {ev.fraud_status ? ` · Fraud: ${ev.fraud_status}` : ""}
                        </p>
                      </li>
                    ))}
                  </ol>
                ) : (
                  <p className="text-muted">Belum ada event pembayaran.</p>
                )}
              </Card>
            </div>
          </>
        );
      }}
    </AsyncView>
  );
}
