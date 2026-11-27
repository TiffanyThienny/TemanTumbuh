"use client";

import { useEffect, useId, useRef, useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import type { Booking } from "@/lib/api/types";
import { teacherBookingActions } from "@/lib/material-actions";
import { acceptBookingSchema } from "@/lib/validation/forms";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { formatDateTime, formatIDR, jakartaLocalToUtcIso } from "@/lib/format";
import { Dialog, useConfirm } from "@/components/ui/dialog";
import { Button, buttonClasses } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { DefinitionList } from "@/components/ui/layout";
import { TextArea, TextField } from "@/components/ui/field";
import { useToast } from "@/components/ui/toast";
import { NewTabHint } from "@/components/ui/sr-only";

type Sub = "accept" | "reschedule" | "complete" | null;

export function BookingDetailDialog({ booking, onClose, onChanged }: { booking: Booking; onClose: () => void; onChanged: () => void }) {
  const toast = useToast();
  const confirm = useConfirm();
  const [sub, setSub] = useState<Sub>(null);
  const [meetingUrl, setMeetingUrl] = useState(booking.meeting_url ?? "");
  const [startLocal, setStartLocal] = useState("");
  const [notes, setNotes] = useState(booking.teacher_notes ?? "");
  const [errors, setErrors] = useState<FieldErrors>({});
  const [busy, setBusy] = useState<string | null>(null);
  const a = teacherBookingActions(booking.status, booking.start_at, booking.end_at);
  const subForm = useRef<HTMLDivElement>(null);
  const opener = useRef<HTMLElement | null>(null);

  // A sub-form opens at the end of the scrollable body; move focus (and with it the scroll
  // position) to its first field so keyboard, screen-reader and small-screen users see it.
  useEffect(() => {
    if (sub) subForm.current?.querySelector<HTMLElement>("input, textarea")?.focus();
  }, [sub]);

  const openSub = (next: Exclude<Sub, null>) => {
    opener.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    setErrors({});
    setSub(next);
  };
  /** "Batal" in a sub-form: focus goes back to the button that opened it. */
  const closeSub = () => {
    setSub(null);
    setErrors({});
    requestAnimationFrame(() => {
      if (opener.current?.isConnected) opener.current.focus();
    });
  };

  const run = async (key: string, fn: () => Promise<unknown>, msg: string) => {
    setBusy(key);
    setErrors({});
    try {
      await fn();
      toast.success(msg);
      onChanged();
      onClose();
    } catch (e) {
      setErrors(serverFieldErrors(e) ?? { form: errorMessage(e) });
    } finally {
      setBusy(null);
    }
  };

  const accept = () => {
    const r = safeParseForm(acceptBookingSchema, { meeting_url: meetingUrl });
    if (!r.ok) return setErrors(r.errors);
    void run("accept", () => teacherApi.acceptBooking(booking.id, r.data.meeting_url), "Konsultasi dikonfirmasi.");
  };
  const reschedule = () => {
    const iso = jakartaLocalToUtcIso(startLocal);
    if (!iso) return setErrors({ start_at: "Pilih tanggal dan jam baru." });
    if (new Date(iso).getTime() <= Date.now()) return setErrors({ start_at: "Jadwal baru harus di masa depan." });
    void run("reschedule", () => teacherApi.rescheduleBooking(booking.id, iso), "Jadwal konsultasi diubah.");
  };

  const saveNotes = () => {
    const body: { meeting_url?: string; teacher_notes?: string } = { teacher_notes: notes };
    if (meetingUrl && meetingUrl !== booking.meeting_url) {
      const r = safeParseForm(acceptBookingSchema, { meeting_url: meetingUrl });
      if (!r.ok) return setErrors(r.errors);
      body.meeting_url = r.data.meeting_url;
    }
    void run("notes", () => teacherApi.patchBooking(booking.id, body), "Catatan disimpan.");
  };

  const moreId = useId();
  const hasSecondary = a.canReject || a.canCancel || a.canReschedule || booking.status === "CONFIRMED";

  return (
    <Dialog
      open
      onClose={onClose}
      title="Detail konsultasi"
      wide
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Tutup
          </Button>
          {booking.status === "CONFIRMED" && booking.meeting_url ? (
            <a href={booking.meeting_url} target="_blank" rel="noopener noreferrer" className={buttonClasses("primary")}>
              Mulai
              <NewTabHint />
            </a>
          ) : null}
          {a.canAccept ? <Button onClick={() => openSub("accept")}>Terima</Button> : null}
        </>
      }
    >
      <div className="space-y-4">
        {errors.form ? (
          <p role="alert" className="rounded-md bg-error-container px-3 py-2 text-sm text-on-error-container">
            {errors.form}
          </p>
        ) : null}
        <DefinitionList
          items={[
            { label: "Status", value: <StatusBadge domain="booking" value={booking.status} /> },
            { label: "Layanan", value: `${booking.service.title} · ${booking.service.duration_minutes} menit · ${formatIDR(booking.service.price)}` },
            { label: "Orang tua", value: booking.parent.name },
            { label: "Jadwal", value: `${formatDateTime(booking.start_at)} – ${formatDateTime(booking.end_at)}` },
            { label: "Topik", value: booking.topic_note || "–" },
            {
              label: "Tautan pertemuan",
              value: booking.meeting_url ? (
                <a href={booking.meeting_url} target="_blank" rel="noopener noreferrer" className="tt-link">
                  {booking.meeting_url}
                  <NewTabHint />
                </a>
              ) : (
                "–"
              ),
            },
            ...(booking.cancel_reason ? [{ label: "Alasan batal", value: booking.cancel_reason }] : []),
            ...(booking.review ? [{ label: "Ulasan", value: `${booking.review.rating}/5 · ${booking.review.comment ?? ""}` }] : []),
          ]}
        />

        {/* Secondary actions live in the scrollable body so the fixed footer keeps only Tutup and the
            primary action; on a small phone a footer of six stacked buttons left little room for content. */}
        {hasSecondary ? (
          <section aria-labelledby={moreId} className="space-y-2">
            <h3 id={moreId} className="text-sm font-semibold text-on-surface-variant">
              Tindakan lain
            </h3>
            <div className="flex flex-wrap gap-2">
              {a.canReject ? (
                <Button
                  variant="destructive"
                  onClick={() =>
                    confirm.open({
                      title: "Tolak konsultasi ini?",
                      description: "Orang tua akan diberi tahu dan pengembalian dana diajukan otomatis.",
                      confirmLabel: "Tolak",
                      destructive: true,
                      reason: { label: "Alasan penolakan" },
                      onConfirm: async (reason) => {
                        await teacherApi.rejectBooking(booking.id, reason);
                        toast.success("Konsultasi ditolak.");
                        onChanged();
                        onClose();
                      },
                    })
                  }
                >
                  Tolak
                </Button>
              ) : null}
              {a.canCancel ? (
                <Button
                  variant="destructive"
                  onClick={() =>
                    confirm.open({
                      title: "Batalkan konsultasi ini?",
                      description: "Orang tua akan diberi tahu dan pengembalian dana diajukan otomatis. Tindakan ini tidak dapat dibatalkan.",
                      confirmLabel: "Batalkan Konsultasi",
                      destructive: true,
                      reason: { label: "Alasan pembatalan" },
                      onConfirm: async (reason) => {
                        await teacherApi.cancelBooking(booking.id, reason);
                        toast.success("Konsultasi dibatalkan.");
                        onChanged();
                        onClose();
                      },
                    })
                  }
                >
                  Batalkan
                </Button>
              ) : null}
              {booking.status === "CONFIRMED" ? (
                <Button
                  variant="secondary"
                  disabledReason={a.noShowReason}
                  onClick={() =>
                    confirm.open({
                      title: "Tandai orang tua tidak hadir?",
                      description: "Sesi dicatat sebagai Tidak Hadir. Tindakan ini tidak dapat dibatalkan.",
                      confirmLabel: "Tandai Tidak Hadir",
                      onConfirm: async () => {
                        await teacherApi.noShowBooking(booking.id);
                        toast.success("Ditandai tidak hadir.");
                        onChanged();
                        onClose();
                      },
                    })
                  }
                >
                  Tidak Hadir
                </Button>
              ) : null}
              {a.canReschedule ? (
                <Button variant="secondary" onClick={() => openSub("reschedule")}>
                  Ubah Jadwal
                </Button>
              ) : null}
              {booking.status === "CONFIRMED" ? (
                <Button variant="secondary" disabledReason={a.completeReason} onClick={() => openSub("complete")}>
                  Tandai Selesai
                </Button>
              ) : null}
            </div>
          </section>
        ) : null}

        {sub === "accept" ? (
          <div ref={subForm} className="rounded-md border border-border p-3">
            <TextField label="Tautan pertemuan (https)" required type="url" value={meetingUrl} error={errors.meeting_url} placeholder="https://meet.example.com/..." onChange={(e) => setMeetingUrl(e.target.value)} />
            <div className="mt-3 flex justify-end gap-2">
              <Button variant="secondary" onClick={closeSub}>
                Batal
              </Button>
              <Button loading={busy === "accept"} onClick={accept}>
                Konfirmasi
              </Button>
            </div>
          </div>
        ) : null}

        {sub === "reschedule" ? (
          <div ref={subForm} className="rounded-md border border-border p-3">
            <TextField label="Jadwal baru (WIB)" required type="datetime-local" value={startLocal} error={errors.start_at} onChange={(e) => setStartLocal(e.target.value)} hint="Waktu Asia/Jakarta." />
            <div className="mt-3 flex justify-end gap-2">
              <Button variant="secondary" onClick={closeSub}>
                Batal
              </Button>
              <Button loading={busy === "reschedule"} onClick={reschedule}>
                Simpan Jadwal
              </Button>
            </div>
          </div>
        ) : null}

        {sub === "complete" ? (
          <div ref={subForm} className="rounded-md border border-border p-3">
            <TextArea label="Catatan sesi (opsional)" value={notes} maxLength={2000} onChange={(e) => setNotes(e.target.value)} />
            <div className="mt-3 flex justify-end gap-2">
              <Button variant="secondary" onClick={closeSub}>
                Batal
              </Button>
              <Button loading={busy === "complete"} onClick={() => run("complete", () => teacherApi.completeBooking(booking.id, notes.trim() || undefined), "Konsultasi ditandai selesai.")}>
                Tandai Selesai
              </Button>
            </div>
          </div>
        ) : null}

        {a.canEditNotes && sub === null ? (
          <div className="rounded-md border border-border p-3">
            <TextArea label="Catatan guru" value={notes} maxLength={2000} onChange={(e) => setNotes(e.target.value)} hint="Catatan hanya berisi informasi yang diberikan orang tua." />
            {booking.status !== "COMPLETED" ? (
              <TextField className="mt-3" label="Tautan pertemuan" type="url" value={meetingUrl} error={errors.meeting_url} onChange={(e) => setMeetingUrl(e.target.value)} />
            ) : null}
            <div className="mt-3 flex justify-end">
              <Button size="sm" variant="secondary" loading={busy === "notes"} onClick={saveNotes}>
                Simpan Catatan
              </Button>
            </div>
          </div>
        ) : null}
      </div>
      {confirm.element}
    </Dialog>
  );
}
