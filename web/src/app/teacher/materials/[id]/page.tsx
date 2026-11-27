"use client";

import { useParams, useRouter } from "next/navigation";
import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import { useMe } from "@/components/shell/app-shell";
import type { FileKind, MaterialDetail, MaterialFile } from "@/lib/api/types";
import { teacherMaterialActions } from "@/lib/material-actions";
import { formatBytes, formatDateTime } from "@/lib/format";
import { statusMeta } from "@/lib/status";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { FileUpload } from "@/components/ui/file-upload";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { MaterialForm } from "@/components/teacher/material-form";
import { NewTabHint, SrOnly } from "@/components/ui/sr-only";

const KIND_LABEL: Record<FileKind, string> = { MAIN: "File utama", PREVIEW: "Pratinjau", COVER: "Sampul" };

/** Upload slots for MAIN / PREVIEW / COVER (rendered as section "Konten dan berkas" of the form). */
function FilesPanel({ m, editable, onChanged }: { m: MaterialDetail; editable: boolean; onChanged: () => void }) {
  const toast = useToast();
  const confirm = useConfirm();
  const files = m.files ?? [];
  const byKind = (k: FileKind): MaterialFile | undefined => files.find((f) => f.kind === k);
  const lockReason = editable ? undefined : "File hanya bisa diubah saat status Draf, Ditolak, atau Tidak Tayang.";

  return (
    <>
      <div className="space-y-4">
        {(["MAIN", "PREVIEW", "COVER"] as FileKind[]).map((kind) => {
          const f = byKind(kind);
          return (
            <div key={kind} className="rounded-md border border-border p-3">
              <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                <h3 className="flex items-center gap-2 font-semibold">
                  {KIND_LABEL[kind]}
                  {kind === "MAIN" ? (
                    <>
                      <span aria-hidden="true" className="text-error">
                        *
                      </span>
                      <SrOnly>(wajib)</SrOnly>
                    </>
                  ) : null}
                  {f ? (
                    <Badge tone="success" icon="check">
                      Terunggah
                    </Badge>
                  ) : kind === "MAIN" ? (
                    <Badge tone="warning" icon="schedule">
                      Belum ada
                    </Badge>
                  ) : null}
                </h3>
                {f ? (
                  <div className="flex min-w-0 flex-wrap items-center gap-2 text-sm">
                    <a href={teacherApi.fileContentUrl(m.id, f.id)} target="_blank" rel="noopener noreferrer" className="tt-link break-all">
                      {f.original_name}
                      <NewTabHint />
                    </a>
                    <span className="text-xs text-muted">
                      {formatBytes(f.size_bytes)} · {formatDateTime(f.created_at)}
                    </span>
                    <Button
                      size="sm"
                      variant="ghost"
                      icon="trash"
                      disabledReason={lockReason}
                      onClick={() =>
                        confirm.open({
                          title: "Hapus file ini?",
                          description: `${f.original_name} akan dihapus dari materi. Tindakan ini tidak dapat dibatalkan.`,
                          confirmLabel: "Hapus",
                          destructive: true,
                          onConfirm: async () => {
                            await teacherApi.deleteFile(m.id, f.id);
                            toast.success("File dihapus.");
                            onChanged();
                          },
                        })
                      }
                    >
                      Hapus<SrOnly>{f.original_name}</SrOnly>
                    </Button>
                  </div>
                ) : (
                  <span className="text-xs text-muted">Belum ada file.</span>
                )}
              </div>
              <FileUpload
                label={`${f ? "Ganti" : "Unggah"} ${KIND_LABEL[kind].toLowerCase()}`}
                path={`teacher/materials/${encodeURIComponent(m.id)}/files`}
                rule={kind}
                extraFields={{ kind }}
                buttonLabel={f ? "Ganti File" : "Pilih File"}
                disabledReason={lockReason}
                onUploaded={() => {
                  toast.success(`${KIND_LABEL[kind]} diunggah.`);
                  onChanged();
                }}
              />
            </div>
          );
        })}
      </div>
      {confirm.element}
    </>
  );
}

function ModerationHistory({ id }: { id: string }) {
  const state = useApi((s) => teacherApi.moderation(id, s), [id]);
  return (
    <Card title="Riwayat review">
      <AsyncView state={state} rows={2} isEmpty={(d) => d.length === 0} empty={<p className="text-muted">Belum ada riwayat review.</p>}>
        {(d) => (
          <ol className="relative space-y-4 border-l-2 border-border pl-4">
            {d.map((h, i) => (
              <li key={`${h.created_at}-${i}`}>
                <p className="text-sm font-semibold">
                  {h.from_status ? `${statusMeta("material", h.from_status).label} → ` : ""}
                  {statusMeta("material", h.to_status).label}
                </p>
                <p className="text-xs text-muted">
                  {h.actor_name} · {formatDateTime(h.created_at)}
                </p>
                {h.reason ? <p className="mt-1 text-sm">Alasan: {h.reason}</p> : null}
              </li>
            ))}
          </ol>
        )}
      </AsyncView>
    </Card>
  );
}

export default function TeacherMaterialDetailPage() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const toast = useToast();
  const me = useMe();
  const confirm = useConfirm();
  const state = useApi((s) => teacherApi.material(id, s), [id]);
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState<string | null>(null);
  const verified = me?.teacher_profile?.verification_status === "VERIFIED";

  const run = async (key: string, fn: () => Promise<unknown>, msg: string) => {
    setBusy(key);
    try {
      await fn();
      toast.success(msg);
      state.reload();
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setBusy(null);
    }
  };

  return (
    <AsyncView state={state}>
      {(m) => {
        const a = teacherMaterialActions(m.status, m.sales_count);
        const hasMain = (m.files ?? []).some((f) => f.kind === "MAIN");
        const submitReason = !verified
          ? "Akun harus terverifikasi admin sebelum mengajukan review."
          : !hasMain
            ? "Unggah file utama terlebih dahulu."
            : dirty
              ? "Simpan perubahan terlebih dahulu."
              : undefined;
        return (
          <>
            <PageHeader
              title={m.title}
              badge={<StatusBadge domain="material" value={m.status} />}
              description={`Diperbarui ${formatDateTime(m.updated_at)}`}
              actions={
                <>
                  <LinkButton href="/teacher/materials" variant="secondary" icon="chevronLeft">
                    Kembali
                  </LinkButton>
                  {a.canDelete ? (
                    <Button
                      variant="destructive"
                      icon="trash"
                      onClick={() =>
                        confirm.open({
                          title: "Hapus materi ini?",
                          description: "Draf materi beserta filenya akan dihapus permanen. Tindakan ini tidak dapat dibatalkan.",
                          confirmLabel: "Hapus",
                          destructive: true,
                          onConfirm: async () => {
                            await teacherApi.deleteMaterial(m.id);
                            toast.success("Materi dihapus.");
                            router.push("/teacher/materials");
                          },
                        })
                      }
                    >
                      Hapus
                    </Button>
                  ) : null}
                  {a.canWithdraw ? (
                    <Button variant="secondary" loading={busy === "withdraw"} onClick={() => run("withdraw", () => teacherApi.withdraw(m.id), "Pengajuan review ditarik. Materi kembali menjadi draf.")}>
                      Tarik Pengajuan
                    </Button>
                  ) : null}
                  {a.canUnpublish ? (
                    <Button
                      variant="secondary"
                      onClick={() =>
                        confirm.open({
                          title: "Turunkan materi ini?",
                          description: "Materi tidak lagi tampil di marketplace. Pembeli yang sudah memiliki tetap bisa mengakses. Kamu bisa mengedit lalu mengajukan ulang.",
                          confirmLabel: "Turunkan",
                          onConfirm: async () => {
                            await teacherApi.unpublish(m.id);
                            toast.success("Materi diturunkan.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Turunkan
                    </Button>
                  ) : null}
                  {a.canSubmit ? (
                    <Button loading={busy === "submit"} disabledReason={submitReason} onClick={() => run("submit", () => teacherApi.submit(m.id), "Materi diajukan untuk review.")}>
                      Ajukan Review
                    </Button>
                  ) : null}
                </>
              }
            />
            {m.status === "REJECTED" && m.rejection_reason ? (
              <div className="mb-4">
                <Banner tone="error">Ditolak admin: {m.rejection_reason}. Perbaiki materi lalu ajukan review lagi.</Banner>
              </div>
            ) : null}
            {m.status === "PENDING" ? (
              <div className="mb-4">
                <Banner tone="warning">Materi sedang direview admin. Tarik pengajuan jika ingin mengedit.</Banner>
              </div>
            ) : null}
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_340px]">
              <div className="min-w-0">
                <MaterialForm
                    key={m.updated_at}
                    initial={m}
                    submitLabel="Simpan Perubahan"
                    submitVariant={a.canSubmit ? "secondary" : "primary"}
                    onDirtyChange={setDirty}
                    filesSection={<FilesPanel m={m} editable={a.editable} onChanged={state.reload} />}
                    readOnlyReason={a.editable ? undefined : "Materi hanya bisa diedit saat status Draf, Ditolak, atau Tidak Tayang."}
                    onSubmit={async (body) => {
                      await teacherApi.updateMaterial(m.id, body);
                      toast.success("Perubahan disimpan.");
                      state.reload();
                    }}
                  />
              </div>
              <div className="space-y-4">
                <ModerationHistory id={m.id} />
              </div>
            </div>
            {confirm.element}
          </>
        );
      }}
    </AsyncView>
  );
}
