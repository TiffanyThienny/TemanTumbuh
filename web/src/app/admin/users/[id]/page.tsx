"use client";

import { useParams } from "next/navigation";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime, formatNumber } from "@/lib/format";
import { ROLE_LABELS } from "@/lib/status";
import { useMe } from "@/components/shell/app-shell";
import { LAST_ADMIN_MESSAGE, withCodeMessages } from "@/components/admin/common";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, DefinitionList, PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge, StatusBadge } from "@/components/ui/badge";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";

/** Keys of `counts` in GET /admin/users/{id} (backend admin.go: orders, bookings, materials). */
const COUNT_LABELS: Record<string, string> = { orders: "Pesanan", bookings: "Konsultasi", materials: "Materi" };

/** Indonesian label for a count key; an unknown key falls back to a readable form of itself. */
function countLabel(key: string): string {
  return COUNT_LABELS[key] ?? key.replace(/_/g, " ");
}

export default function AdminUserDetailPage() {
  const { id } = useParams<{ id: string }>();
  const me = useMe();
  const toast = useToast();
  const confirm = useConfirm();
  const state = useApi((s) => adminApi.user(id, s), [id]);

  return (
    <AsyncView state={state}>
      {(d) => {
        const u = d.user;
        const isSelf = me?.user.id === u.id;
        return (
          <>
            <PageHeader
              title={u.name}
              badge={<StatusBadge domain="user" value={u.status} />}
              description={u.email}
              actions={
                <>
                  <LinkButton href="/admin/users" variant="secondary" icon="chevronLeft">
                    Kembali
                  </LinkButton>
                  {u.status === "ACTIVE" ? (
                    <Button
                      variant="destructive"
                      icon="block"
                      disabledReason={isSelf ? "Kamu tidak dapat menonaktifkan akunmu sendiri." : undefined}
                      onClick={() =>
                        confirm.open({
                          title: `Nonaktifkan ${u.name}?`,
                          description: "Pengguna tidak dapat masuk dan semua sesi aktifnya berakhir. Tindakan ini dicatat di log audit.",
                          confirmLabel: "Nonaktifkan",
                          destructive: true,
                          reason: { label: "Alasan penonaktifan" },
                          onConfirm: async (reason) => {
                            await withCodeMessages(() => adminApi.suspendUser(u.id, reason), { LAST_ADMIN: LAST_ADMIN_MESSAGE });
                            toast.success("Pengguna dinonaktifkan.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Nonaktifkan
                    </Button>
                  ) : (
                    <Button
                      icon="check"
                      onClick={() =>
                        confirm.open({
                          title: `Aktifkan ${u.name}?`,
                          description: "Pengguna dapat masuk kembali.",
                          confirmLabel: "Aktifkan",
                          onConfirm: async () => {
                            await adminApi.activateUser(u.id);
                            toast.success("Pengguna diaktifkan.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Aktifkan
                    </Button>
                  )}
                </>
              }
            />
            {u.status === "SUSPENDED" ? (
              <div className="mb-4">
                <Banner tone="warning">
                  <p className="font-semibold">Akun ini dinonaktifkan.</p>
                  {/* Plain text only: the reason is admin input and is never rendered as HTML. */}
                  <p className="break-words whitespace-pre-line">
                    {d.suspended_reason?.trim() ? `Alasan penonaktifan: ${d.suspended_reason.trim()}` : "Alasan tidak tercatat."}
                  </p>
                </Banner>
              </div>
            ) : null}
            {u.role === "PARENT" ? (
              <div className="mb-4">
                <Banner tone="info">Akun orang tua digunakan di aplikasi Android. Aktivitas belajar anak tercatat di akun ini; anak tidak memiliki akun sendiri.</Banner>
              </div>
            ) : null}
            <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
              <Card title="Akun">
                <DefinitionList
                  items={[
                    { label: "Peran", value: <Badge tone="neutral">{ROLE_LABELS[u.role] ?? u.role}</Badge> },
                    { label: "Email", value: u.email },
                    { label: "Telepon", value: u.phone ?? "–" },
                    { label: "Bahasa", value: u.language === "en" ? "English" : "Bahasa Indonesia" },
                    { label: "Terdaftar", value: formatDateTime(u.created_at) },
                  ]}
                />
              </Card>
              {d.counts && Object.keys(d.counts).length ? (
                <Card title="Ringkasan">
                  <DefinitionList items={Object.entries(d.counts).map(([k, v]) => ({ label: countLabel(k), value: formatNumber(v) }))} />
                </Card>
              ) : null}
              {d.teacher_profile ? (
                <Card title="Profil guru" actions={<LinkButton href={`/admin/teachers/${u.id}`} variant="ghost" size="sm">Lihat verifikasi</LinkButton>}>
                  <DefinitionList
                    items={[
                      { label: "Verifikasi", value: <StatusBadge domain="verification" value={d.teacher_profile.verification_status} /> },
                      { label: "Keahlian", value: d.teacher_profile.expertise?.join(", ") || "–" },
                      { label: "Bio", value: d.teacher_profile.bio || "–" },
                    ]}
                  />
                </Card>
              ) : null}
            </div>
            {confirm.element}
          </>
        );
      }}
    </AsyncView>
  );
}
