"use client";

import { useParams } from "next/navigation";
import { adminApi } from "@/lib/api/admin";
import { resolveFileUrl } from "@/lib/api/client";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime } from "@/lib/format";
import { statusMeta } from "@/lib/status";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, DefinitionList, PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { Icon } from "@/components/ui/icon";
import { NewTabHint } from "@/components/ui/sr-only";

export default function AdminTeacherDetailPage() {
  const { id } = useParams<{ id: string }>();
  const toast = useToast();
  const confirm = useConfirm();
  const state = useApi((s) => adminApi.teacher(id, s), [id]);

  return (
    <AsyncView state={state}>
      {(d) => {
        const p = d.profile;
        const pending = p.verification_status === "PENDING";
        const photo = resolveFileUrl(p.photo_url);
        // The document always streams through the authenticated BFF proxy, never a direct backend URL.
        const docUrl = adminApi.teacherDocumentUrl(p.user_id);
        return (
          <>
            <PageHeader
              title={p.name}
              badge={<StatusBadge domain="verification" value={p.verification_status} />}
              description={p.email}
              actions={
                <>
                  <LinkButton href="/admin/teachers" variant="secondary" icon="chevronLeft">
                    Kembali
                  </LinkButton>
                  {pending ? (
                    <>
                      <Button
                        variant="destructive"
                        onClick={() =>
                          confirm.open({
                            title: "Tolak verifikasi guru?",
                            description: "Guru akan menerima alasan penolakan dan dapat mengajukan ulang.",
                            confirmLabel: "Tolak",
                            destructive: true,
                            reason: { label: "Alasan penolakan" },
                            onConfirm: async (reason) => {
                              await adminApi.rejectTeacher(p.user_id, reason);
                              toast.success("Verifikasi ditolak.");
                              state.reload();
                            },
                          })
                        }
                      >
                        Tolak
                      </Button>
                      <Button
                        icon="check"
                        onClick={() =>
                          confirm.open({
                            title: "Setujui verifikasi guru?",
                            description: "Guru dapat mengajukan materi dan membuka layanan konsultasi.",
                            confirmLabel: "Setujui",
                            onConfirm: async () => {
                              await adminApi.approveTeacher(p.user_id);
                              toast.success("Guru terverifikasi.");
                              state.reload();
                            },
                          })
                        }
                      >
                        Setujui
                      </Button>
                    </>
                  ) : null}
                </>
              }
            />
            {p.verification_status === "REJECTED" && p.rejection_reason ? (
              <div className="mb-4">
                <Banner tone="error">Alasan penolakan: {p.rejection_reason}</Banner>
              </div>
            ) : null}
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_380px]">
              <div className="min-w-0 space-y-4">
                <Card title="Profil">
                  <div className="flex flex-wrap items-start gap-4">
                    {photo ? (
                      // eslint-disable-next-line @next/next/no-img-element -- private proxied image
                      <img src={photo} alt={`Foto ${p.name}`} className="h-20 w-20 rounded-full object-cover" />
                    ) : null}
                    <div className="min-w-0 flex-1">
                      <DefinitionList
                        items={[
                          { label: "Bio", value: p.bio || "–" },
                          { label: "Keahlian", value: p.expertise?.join(", ") || "–" },
                          { label: "Bahasa", value: p.languages?.join(", ") || "–" },
                          { label: "Kualifikasi", value: p.qualifications || "–" },
                          { label: "Diverifikasi", value: formatDateTime(p.verified_at) },
                          { label: "Rating", value: p.rating_count ? `${p.rating_avg?.toFixed(1) ?? "–"} (${p.rating_count} ulasan)` : "Belum ada ulasan" },
                        ]}
                      />
                    </div>
                  </div>
                </Card>
                <Card title="Dokumen verifikasi">
                  <p className="mb-3 text-sm text-muted">Dokumen terbaru yang diunggah guru. Dibuka melalui sesi admin kamu.</p>
                  <a href={docUrl} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-2 tt-link">
                    <Icon name="external" size={18} />
                    Buka dokumen verifikasi
                    <NewTabHint />
                  </a>
                  <p className="mt-2 text-xs text-muted">Jika guru belum mengunggah dokumen, tautan akan menampilkan pesan &quot;tidak ditemukan&quot;.</p>
                </Card>
              </div>
              <Card title="Riwayat verifikasi">
                {d.verification_history?.length ? (
                  <ol className="relative space-y-4 border-l-2 border-border pl-4">
                    {d.verification_history.map((h, i) => (
                      <li key={`${h.created_at}-${i}`}>
                        <p className="text-sm font-semibold">{statusMeta("verification", h.status).label}</p>
                        <p className="text-xs text-muted">{formatDateTime(h.created_at)}</p>
                        {h.note ? <p className="mt-1 text-sm">Catatan guru: {h.note}</p> : null}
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
