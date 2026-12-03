"use client";

import { useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import type { ConsultationMessage, ConsultationSession } from "@/lib/api/types";
import { useApi } from "@/lib/hooks/use-api";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card } from "@/components/ui/layout";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { SrOnly } from "@/components/ui/sr-only";
import { endReasonText, loadAllMessages } from "./consultation-session";
import { MessageList } from "./consultation-chat";

/** Read-only transcript of one past session. Loaded only when opened. */
function Transcript({ session, parentName }: { session: ConsultationSession; parentName: string }) {
  const state = useApi<ConsultationMessage[]>((s) => loadAllMessages((after) => teacherApi.messages(session.id, after, s)), [session.id]);
  return (
    <AsyncView state={state} rows={2}>
      {(messages) => <MessageList messages={messages} parentName={parentName} live={false} label={`Transkrip sesi ${formatDateTime(session.started_at)}`} />}
    </AsyncView>
  );
}

/** Sessions of a booking, newest first (`GET /teacher/bookings/{id}/sessions`). Transcripts are read-only. */
export function ConsultationHistory({
  state,
  parentName,
}: {
  state: { data: ConsultationSession[] | undefined; error: unknown; loading: boolean; reload: () => void };
  parentName: string;
}) {
  const [open, setOpen] = useState<string | null>(null);
  return (
    <Card title="Riwayat sesi">
      <AsyncView
        state={state}
        rows={2}
        isEmpty={(d) => d.length === 0}
        empty={<EmptyState icon="history" title="Belum ada sesi" description="Sesi chat yang sudah berlangsung untuk konsultasi ini akan muncul di sini." />}
      >
        {(sessions) => (
          <ul className="space-y-3">
            {sessions.map((s) => {
              const active = s.status === "ACTIVE";
              const expanded = open === s.id;
              return (
                <li key={s.id} className="rounded-md border border-border p-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="min-w-0 text-sm">
                      <p className="font-semibold">
                        {formatDateTime(s.started_at)}
                        {s.ended_at ? ` – ${formatDateTime(s.ended_at)}` : ""}
                      </p>
                      <p className="text-muted">{active ? "Sedang berlangsung" : endReasonText(s.end_reason)}</p>
                    </div>
                    <div className="flex items-center gap-2">
                      {active ? (
                        <Badge tone="success" icon="chat">
                          Aktif
                        </Badge>
                      ) : (
                        <Badge tone="neutral" icon="block">
                          Berakhir
                        </Badge>
                      )}
                      {!active ? (
                        <Button size="sm" variant="ghost" aria-expanded={expanded} onClick={() => setOpen(expanded ? null : s.id)}>
                          {expanded ? "Tutup transkrip" : "Lihat transkrip"}
                          <SrOnly>sesi {formatDateTime(s.started_at)}</SrOnly>
                        </Button>
                      ) : null}
                    </div>
                  </div>
                  {expanded ? (
                    <div className="mt-3">
                      <Transcript session={s} parentName={parentName} />
                    </div>
                  ) : null}
                </li>
              );
            })}
          </ul>
        )}
      </AsyncView>
    </Card>
  );
}
