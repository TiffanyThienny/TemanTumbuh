"use client";

import { useEffect, useId, useRef, useState, useSyncExternalStore, type KeyboardEvent } from "react";
import type { Booking, ConsultationMessage, ConsultationSession } from "@/lib/api/types";
import { CHAT_MESSAGE_MAX, chatMessageSchema } from "@/lib/validation/forms";
import { safeParseForm } from "@/lib/validation/util";
import { formatDateTime, formatTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card } from "@/components/ui/layout";
import { Banner } from "@/components/ui/states";
import { TextArea } from "@/components/ui/field";
import { useConfirm } from "@/components/ui/dialog";
import { ConsultationSessionController, endReasonText, sessionWindow, type SessionDeps, type SessionPhase } from "./consultation-session";
import { VideoCallPanel, isVideoChannel } from "./video-call";

export function SessionStatusBadge({ phase }: { phase: SessionPhase }) {
  if (phase === "active")
    return (
      <Badge tone="success" icon="chat">
        Aktif
      </Badge>
    );
  if (phase === "ended")
    return (
      <Badge tone="neutral" icon="block">
        Berakhir
      </Badge>
    );
  if (phase === "starting")
    return (
      <Badge tone="info" icon="schedule">
        Menghubungkan…
      </Badge>
    );
  return (
    <Badge tone="neutralOutline" icon="schedule">
      Belum dimulai
    </Badge>
  );
}

function joinedText(at: string | null) {
  return at ? `bergabung ${formatTime(at)}` : "belum bergabung";
}

/** Messages of one session, oldest first. `live` makes it a polite live region for new messages. */
export function MessageList({ messages, parentName, live, label }: { messages: ConsultationMessage[]; parentName: string; live: boolean; label: string }) {
  const ref = useRef<HTMLOListElement>(null);
  useEffect(() => {
    const el = ref.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [messages.length]);

  const empty = messages.length === 0;
  const emptyText = <p className="rounded-md bg-surface-variant px-3 py-4 text-center text-sm text-muted">Belum ada pesan.</p>;
  // Read-only transcript without messages: just the empty text.
  if (empty && !live) return emptyText;
  // A live list is always in the DOM (empty too) before the first message arrives: several screen
  // readers do not announce content of a live region that is inserted together with the region (L6).
  return (
    <>
      {empty ? emptyText : null}
      <ol
        ref={ref}
        aria-label={label}
        role={live ? "log" : undefined}
        aria-live={live ? "polite" : undefined}
        // Scrollable region must be reachable by keyboard (only when it has content).
        tabIndex={empty ? undefined : 0}
        className={empty ? "" : "max-h-96 space-y-2 overflow-y-auto rounded-md border border-border bg-surface p-3"}
      >
        {messages.map((m) => {
          const mine = m.sender_role === "TEACHER";
          return (
            <li key={m.id} className={`flex ${mine ? "justify-end" : "justify-start"}`}>
              <div
                className={`max-w-[80%] rounded-md px-3 py-2 text-sm ${mine ? "bg-primary-container text-on-primary-container" : "bg-surface-variant text-on-surface"}`}
              >
                <p className="text-xs font-semibold">
                  {mine ? "Kamu" : parentName} · <time dateTime={m.created_at}>{formatTime(m.created_at)}</time>
                </p>
                <p className="mt-1 break-words whitespace-pre-wrap">{m.body}</p>
              </div>
            </li>
          );
        })}
      </ol>
    </>
  );
}

/**
 * In-app consultation chat for one CONFIRMED booking (TT-031, ADR 0019).
 * Nothing starts on mount: the Teacher must click "Mulai sesi konsultasi" / "Gabung sesi".
 * Hiding or leaving the page ends the session (LEFT_APP); it is never resumed automatically.
 */
export function ConsultationChat({
  booking,
  hasActiveSession,
  onSessionChange,
  deps,
}: {
  booking: Booking;
  /** The history shows an ACTIVE session (started by the parent): the button says "Gabung sesi". */
  hasActiveSession: boolean;
  /** Called after a session started or ended, so the history can reload. */
  onSessionChange?: () => void;
  /** Test seam; defaults to the BFF API. */
  deps?: SessionDeps;
}) {
  const [ctl] = useState(() => new ConsultationSessionController(booking.id, deps));
  const snap = useSyncExternalStore(ctl.subscribe, ctl.getSnapshot, ctl.getSnapshot);
  const [draft, setDraft] = useState("");
  const [draftError, setDraftError] = useState<string>();
  const [now, setNow] = useState(() => Date.now());
  const confirm = useConfirm();
  const inputWrap = useRef<HTMLDivElement>(null);
  const endedHeading = useRef<HTMLHeadingElement>(null);
  const headingId = useId();

  // Leaving ends the session: tab hidden, page unloaded (pagehide) or component unmounted (route change).
  // There is deliberately no handler that restarts anything on visible/focus/pageshow.
  useEffect(() => {
    const onVisibility = () => {
      if (document.visibilityState === "hidden") ctl.leave();
    };
    const onPageHide = () => ctl.leave();
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("pagehide", onPageHide);
    return () => {
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("pagehide", onPageHide);
      ctl.leave();
    };
  }, [ctl]);

  // Re-evaluate the start window while the page is open.
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 15_000);
    return () => clearInterval(t);
  }, []);

  // Focus: into the message field when a session becomes active, onto "Sesi berakhir" when it ends.
  const phase = snap.phase;
  const notify = useRef(onSessionChange);
  useEffect(() => {
    notify.current = onSessionChange;
  });
  useEffect(() => {
    if (phase === "active") inputWrap.current?.querySelector("textarea")?.focus();
    if (phase === "ended") endedHeading.current?.focus();
    if (phase === "active" || phase === "ended") notify.current?.();
  }, [phase]);

  const win = sessionWindow(booking.start_at, booking.end_at, now);
  const notConfirmed = booking.status !== "CONFIRMED" ? "Sesi hanya bisa dimulai untuk konsultasi yang sudah dikonfirmasi." : undefined;
  const startDisabledReason = notConfirmed ?? win.reason;

  const submit = async () => {
    const r = safeParseForm(chatMessageSchema, { body: draft });
    if (!r.ok) {
      setDraftError(r.errors.body);
      return;
    }
    setDraftError(undefined);
    if (await ctl.send(r.data.body)) setDraft("");
  };

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault();
      void submit();
    }
  };

  const askEnd = () =>
    confirm.open({
      title: "Akhiri sesi konsultasi?",
      description: "Sesi yang sudah berakhir tidak bisa dilanjutkan. Untuk melanjutkan, kamu perlu memulai sesi baru.",
      confirmLabel: "Akhiri sesi",
      destructive: true,
      onConfirm: () => ctl.end(),
    });

  const s: ConsultationSession | null = snap.session;
  const parentName = booking.parent.name;
  const startLabel = hasActiveSession ? "Gabung sesi" : "Mulai sesi konsultasi";

  return (
    <Card title={<span id={headingId}>Chat konsultasi</span>} actions={<SessionStatusBadge phase={phase} />}>
      <div className="space-y-3">
        {snap.error ? <Banner tone="error">{snap.error}</Banner> : null}

        {phase === "idle" || phase === "starting" ? (
          <>
            <p className="text-sm text-muted">
              Konsultasi berlangsung {isVideoChannel(booking.service.channel) ? "lewat video call dan chat" : "lewat chat"} di TemanTumbuh. Sesi aktif
              selama halaman ini terbuka. Menutup, meninggalkan, atau menyembunyikan halaman ini akan mengakhiri sesi.
            </p>
            <div>
              <Button icon="chat" loading={phase === "starting"} disabledReason={startDisabledReason} onClick={() => void ctl.start()}>
                {startLabel}
              </Button>
            </div>
          </>
        ) : null}

        {phase === "active" && s ? (
          <>
            <Banner tone="info">Jangan tutup atau tinggalkan halaman ini selama sesi. Meninggalkan halaman akan mengakhiri sesi.</Banner>
            <dl className="grid gap-1 text-sm sm:grid-cols-2">
              <div>
                <dt className="inline font-semibold">Kamu: </dt>
                <dd className="inline">{joinedText(s.teacher_joined_at)}</dd>
              </div>
              <div>
                <dt className="inline font-semibold">{parentName}: </dt>
                <dd className="inline">{joinedText(s.parent_joined_at)}</dd>
              </div>
            </dl>
            {snap.connectionIssue ? <Banner tone="warning">Koneksi terganggu. Mencoba lagi…</Banner> : null}
            {isVideoChannel(booking.service.channel) ? <VideoCallPanel sessionId={s.id} parentName={parentName} /> : null}
          </>
        ) : null}

        {phase === "ended" && s ? (
          <div className="rounded-md border border-border bg-surface-variant p-3">
            <h3 ref={endedHeading} tabIndex={-1} className="font-semibold">
              Sesi berakhir
            </h3>
            <p className="text-sm">{endReasonText(s.end_reason)}</p>
            {s.ended_at ? <p className="text-xs text-muted">Berakhir {formatDateTime(s.ended_at)}</p> : null}
            <div className="mt-3">
              <Button icon="chat" variant="secondary" disabledReason={startDisabledReason} onClick={() => void ctl.start()}>
                Mulai sesi baru
              </Button>
            </div>
          </div>
        ) : null}

        {s && phase !== "idle" ? <MessageList messages={snap.messages} parentName={parentName} live={phase === "active"} label="Pesan sesi ini" /> : null}

        {phase === "active" ? (
          <div ref={inputWrap} className="space-y-2">
            <TextArea
              label="Pesan"
              value={draft}
              maxLength={CHAT_MESSAGE_MAX}
              error={draftError}
              hint="Enter untuk mengirim, Shift+Enter untuk baris baru."
              onKeyDown={onKeyDown}
              onChange={(e) => {
                setDraft(e.target.value);
                if (draftError) setDraftError(undefined);
              }}
            />
            <div className="flex flex-wrap justify-between gap-2">
              <Button variant="destructive" loading={snap.ending} onClick={askEnd}>
                Akhiri sesi
              </Button>
              <Button icon="chat" loading={snap.sending} onClick={() => void submit()}>
                Kirim
              </Button>
            </div>
          </div>
        ) : null}
      </div>
      {confirm.element}
    </Card>
  );
}
