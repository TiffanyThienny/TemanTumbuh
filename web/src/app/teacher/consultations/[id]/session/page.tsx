"use client";

import { useParams } from "next/navigation";
import { teacherApi } from "@/lib/api/teacher";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime } from "@/lib/format";
import { AsyncView } from "@/components/ui/states";
import { Card, DefinitionList, PageHeader } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { ConsultationChat } from "@/components/teacher/consultation-chat";
import { ConsultationHistory } from "@/components/teacher/consultation-history";

/**
 * In-app consultation session for one booking (TT-031, ADR 0019). The URL holds only the booking id;
 * opening this page never starts or rejoins a session (an explicit click does).
 */
export default function TeacherConsultationSessionPage() {
  const { id } = useParams<{ id: string }>();
  const booking = useApi((s) => teacherApi.booking(id, s), [id]);
  const history = useApi((s) => teacherApi.bookingSessions(id, s), [id]);

  return (
    <>
      <PageHeader
        title="Sesi konsultasi"
        description="Konsultasi berlangsung hanya di TemanTumbuh, lewat chat atau video call. Tidak ada tautan pertemuan di luar aplikasi."
        actions={
          <LinkButton href="/teacher/consultations" variant="secondary">
            Kembali ke Konsultasi
          </LinkButton>
        }
      />
      <AsyncView state={booking}>
        {(b) => (
          <div className="grid gap-4 lg:grid-cols-[2fr_1fr]">
            <div className="min-w-0 space-y-4">
              <ConsultationChat
                key={b.id}
                booking={b}
                hasActiveSession={history.data?.[0]?.status === "ACTIVE"}
                onSessionChange={history.reload}
              />
              <ConsultationHistory state={history} parentName={b.parent.name} />
            </div>
            <Card title="Detail">
              <DefinitionList
                items={[
                  { label: "Status", value: <StatusBadge domain="booking" value={b.status} /> },
                  { label: "Orang tua", value: b.parent.name },
                  { label: "Layanan", value: `${b.service.title} · ${b.service.duration_minutes} menit` },
                  { label: "Jadwal", value: `${formatDateTime(b.start_at)} – ${formatDateTime(b.end_at)}` },
                  { label: "Topik", value: b.topic_note || "–" },
                ]}
              />
            </Card>
          </div>
        )}
      </AsyncView>
    </>
  );
}
