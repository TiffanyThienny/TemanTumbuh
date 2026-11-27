"use client";

import { useParams } from "next/navigation";
import { adminApi } from "@/lib/api/admin";
import { resolveFileUrl } from "@/lib/api/client";
import { useApi } from "@/lib/hooks/use-api";
import type { FileKind } from "@/lib/api/types";
import { adminMaterialActions } from "@/lib/material-actions";
import { formatBytes, formatDateTime, formatIDR, formatNumber } from "@/lib/format";
import { MATERIAL_TYPE_LABELS, ROLE_LABELS, statusMeta } from "@/lib/status";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, DefinitionList, PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { Icon } from "@/components/ui/icon";
import { NewTabHint, SrOnly } from "@/components/ui/sr-only";

const KIND_LABEL: Record<FileKind, string> = { MAIN: "File utama", PREVIEW: "Pratinjau", COVER: "Sampul" };

const ACTION_LABEL: Record<string, string> = {
  // Values of moderation_records.action in the backend.
  EDITED: "Diubah guru",
  SUBMITTED: "Diajukan untuk review",
  WITHDRAWN: "Pengajuan ditarik",
  TEACHER_UNPUBLISHED: "Diturunkan oleh guru",
  ADMIN_APPROVED: "Disetujui",
  ADMIN_REJECTED: "Ditolak",
  ADMIN_UNPUBLISHED: "Diturunkan oleh admin",
  ADMIN_REPUBLISHED: "Ditayangkan ulang",
};

export default function AdminMaterialDetailPage() {
  const { id } = useParams<{ id: string }>();
  const toast = useToast();
  const confirm = useConfirm();
  const state = useApi((s) => adminApi.material(id, s), [id]);

  return (
    <AsyncView state={state}>
      {(d) => {
        const m = d.material;
        const act = adminMaterialActions(m.status);
        const cover = resolveFileUrl(m.cover_url);
        return (
          <>
            <PageHeader
              title={m.title}
              badge={
                <>
                  <StatusBadge domain="material" value={m.status} />
                  {m.featured ? <Badge tone="info">Unggulan</Badge> : null}
                </>
              }
              description={`Oleh ${m.teacher?.name ?? "–"}`}
              actions={
                <>
                  <LinkButton href="/admin/materials" variant="secondary" icon="chevronLeft">
                    Kembali
                  </LinkButton>
                  {act.canReject ? (
                    <Button
                      variant="destructive"
                      onClick={() =>
                        confirm.open({
                          title: "Tolak materi?",
                          description: "Guru akan menerima alasan penolakan dan dapat memperbaiki lalu mengajukan ulang.",
                          confirmLabel: "Tolak",
                          destructive: true,
                          reason: { label: "Alasan penolakan" },
                          onConfirm: async (reason) => {
                            await adminApi.rejectMaterial(m.id, reason);
                            toast.success("Materi ditolak.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Tolak
                    </Button>
                  ) : null}
                  {act.canApprove ? (
                    <Button
                      icon="check"
                      onClick={() =>
                        confirm.open({
                          title: "Setujui materi?",
                          // Price 0 is never sold (NOT_FOR_SALE); it is reachable only through a subscription.
                          description:
                            m.price > 0
                              ? `Materi akan tayang di katalog dan dapat dibeli orang tua${m.subscription_eligible ? ", atau dibuka dengan langganan aktif" : ""}.`
                              : m.subscription_eligible
                                ? "Materi akan tayang di katalog. Harganya Rp 0, jadi tidak dijual satuan: orang tua hanya dapat membukanya dengan langganan aktif."
                                : "Materi akan tayang di katalog, tetapi belum dapat dibeli atau dibuka: harganya Rp 0 dan tidak termasuk langganan.",
                          confirmLabel: "Setujui",
                          onConfirm: async () => {
                            await adminApi.approveMaterial(m.id);
                            toast.success("Materi disetujui.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Setujui
                    </Button>
                  ) : null}
                  {act.canUnpublish ? (
                    <Button
                      variant="destructive"
                      icon="hidden"
                      onClick={() =>
                        confirm.open({
                          title: "Turunkan materi?",
                          description: "Materi tidak lagi tampil di katalog. Pembeli yang sudah memiliki tetap dapat mengakses.",
                          confirmLabel: "Turunkan",
                          destructive: true,
                          reason: { label: "Alasan penurunan" },
                          onConfirm: async (reason) => {
                            await adminApi.unpublishMaterial(m.id, reason);
                            toast.success("Materi diturunkan.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Turunkan
                    </Button>
                  ) : null}
                  {act.canRepublish ? (
                    <Button
                      icon="refresh"
                      onClick={() =>
                        confirm.open({
                          title: "Tayangkan ulang materi?",
                          description: "Materi akan kembali tampil di katalog.",
                          confirmLabel: "Tayangkan ulang",
                          onConfirm: async () => {
                            await adminApi.republishMaterial(m.id);
                            toast.success("Materi ditayangkan ulang.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Tayangkan ulang
                    </Button>
                  ) : null}
                  {act.canFeature || m.featured ? (
                    <Button
                      variant="secondary"
                      icon="sparkle"
                      aria-pressed={m.featured}
                      onClick={() =>
                        confirm.open({
                          title: m.featured ? "Lepas status unggulan?" : "Jadikan materi unggulan?",
                          description: m.featured ? "Materi tidak lagi ditonjolkan di katalog." : "Materi akan ditonjolkan di katalog aplikasi orang tua.",
                          confirmLabel: m.featured ? "Lepas unggulan" : "Jadikan unggulan",
                          onConfirm: async () => {
                            await adminApi.featureMaterial(m.id, !m.featured);
                            toast.success(m.featured ? "Status unggulan dilepas." : "Materi dijadikan unggulan.");
                            state.reload();
                          },
                        })
                      }
                    >
                      {m.featured ? "Lepas Unggulan" : "Jadikan Unggulan"}
                    </Button>
                  ) : null}
                </>
              }
            />
            {m.status === "REJECTED" && m.rejection_reason ? (
              <div className="mb-4">
                <Banner tone="error">Alasan penolakan: {m.rejection_reason}</Banner>
              </div>
            ) : null}
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_380px]">
              <div className="min-w-0 space-y-4">
                <Card title="Informasi materi">
                  <div className="flex flex-wrap items-start gap-4">
                    {cover ? (
                      // eslint-disable-next-line @next/next/no-img-element -- proxied image
                      <img src={cover} alt={`Sampul ${m.title}`} className="h-28 w-28 rounded-md object-cover" />
                    ) : null}
                    <div className="min-w-0 flex-1">
                      <DefinitionList
                        items={[
                          { label: "Deskripsi", value: <span className="whitespace-pre-line">{m.description || "–"}</span> },
                          { label: "Kategori", value: m.category?.name ?? "–" },
                          { label: "Jenis", value: MATERIAL_TYPE_LABELS[m.material_type] ?? m.material_type },
                          { label: "Bahasa", value: m.language === "en" ? "Inggris" : "Indonesia" },
                          { label: "Harga", value: formatIDR(m.price) },
                          { label: "Termasuk langganan", value: m.subscription_eligible ? "Ya" : "Tidak" },
                          { label: "Terjual", value: formatNumber(m.sales_count) },
                          { label: "Dibuat", value: formatDateTime(m.created_at) },
                          { label: "Diperbarui", value: formatDateTime(m.updated_at) },
                        ]}
                      />
                    </div>
                  </div>
                </Card>
                <Card title="File">
                  {d.files?.length ? (
                    <ul className="divide-y divide-border">
                      {d.files.map((f) => (
                        <li key={f.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                          <div className="min-w-0">
                            {/* Truncated visually; the tooltip shows the full name. */}
                            <p className="truncate font-semibold" title={f.original_name}>
                              {f.original_name}
                            </p>
                            <p className="text-xs text-muted">
                              {KIND_LABEL[f.kind] ?? f.kind} · {f.mime_type} · {formatBytes(f.size_bytes)}
                            </p>
                          </div>
                          <a
                            href={adminApi.materialFileUrl(m.id, f.id)}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="inline-flex items-center gap-1 text-sm tt-link"
                          >
                            <Icon name="external" size={16} />
                            Buka<SrOnly>{f.original_name}</SrOnly>
                            <NewTabHint />
                          </a>
                        </li>
                      ))}
                    </ul>
                  ) : (
                    <p className="text-muted">Belum ada file.</p>
                  )}
                </Card>
              </div>
              <Card title="Riwayat moderasi">
                {d.moderation?.length ? (
                  <ol className="relative space-y-4 border-l-2 border-border pl-4">
                    {d.moderation.map((h, i) => (
                      <li key={`${h.created_at}-${i}`}>
                        <p className="text-sm font-semibold">{ACTION_LABEL[h.action] ?? h.action}</p>
                        <p className="text-xs text-muted">
                          {h.from_status ? `${statusMeta("material", h.from_status).label} → ` : ""}
                          {statusMeta("material", h.to_status).label}
                        </p>
                        <p className="text-xs text-muted">
                          {h.actor_name}
                          {h.actor_role ? ` (${ROLE_LABELS[h.actor_role] ?? h.actor_role})` : ""} · {formatDateTime(h.created_at)}
                        </p>
                        {h.reason ? <p className="mt-1 text-sm">Alasan: {h.reason}</p> : null}
                      </li>
                    ))}
                  </ol>
                ) : (
                  <p className="text-muted">Belum ada riwayat.</p>
                )}
              </Card>
            </div>
            {confirm.element}
          </>
        );
      }}
    </AsyncView>
  );
}
