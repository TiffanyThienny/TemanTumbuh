"use client";

import { useEffect, useId, useRef, useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { ApiError, errorMessage } from "@/lib/api/errors";
import type { Booking } from "@/lib/api/types";
import { teacherBookingActions } from "@/lib/material-actions";
import { serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { bookingMaxDate, formatDate, formatDateTime, formatIDR, jakartaDateString, jakartaLocalToUtcIso } from "@/lib/format";
import { Dialog, useConfirm } from "@/components/ui/dialog";
import { Button, LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { DefinitionList } from "@/components/ui/layout";
import { TextArea, TextField } from "@/components/ui/field";
import { useToast } from "@/components/ui/toast";
import { consultationSessionHref } from "./consultation-session-links";

type Sub = "reschedule" | "complete" | null;

export function BookingDetailDialog({ booking, onClose, onChanged }: { booking: Booking; onClose: () => void; onChanged: () => void }) {
  const toast = useToast();
  const confirm = useConfirm();
  const [sub, setSub] = useState<Sub>(null);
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
      // BOOKING_TOO_FAR carries `details.max_date`, not a field error: show its message on the date field.
      if (e instanceof ApiError && e.code === "BOOKING_TOO_FAR") setErrors({ start_at: errorMessage(e) });
      else setErrors(serverFieldErrors(e) ?? { form: errorMessage(e) });
    } finally {
      setBusy(null);
    }
  };

  // ADR 0019: accepting no longer asks for a meeting link; the session runs in the in-app chat.
  const accept = () =>
    confirm.open({
      title: "Terima konsultasi ini?",
      description: "Sesi konsultasi berlangsung lewat chat di TemanTumbuh. Kamu bisa memulainya 10 menit sebelum jadwal.",
      confirmLabel: "Terima",
      onConfirm: async () => {
        await teacherApi.acceptBooking(booking.id);
        toast.success("Konsultasi dikonfirmasi.");
        onChanged();
        onClose();
      },
    });
  const reschedule = () => {
    const iso = jakartaLocalToUtcIso(startLocal);
    if (!iso) return setErrors({ start_at: "Pilih tanggal dan jam baru." });
    if (new Date(iso).getTime() <= Date.now()) return setErrors({ start_at: "Jadwal baru harus di masa depan." });
    const maxDate = bookingMaxDate();
    if (startLocal.slice(0, 10) > maxDate)
      return setErrors({ start_at: `Jadwal hanya bisa diatur paling lambat 1 bulan ke depan (sampai ${formatDate(maxDate)}).` });
    void run("reschedule", () => teacherApi.rescheduleBooking(booking.id, iso), "Jadwal konsultasi diubah.");
  };

  const saveNotes = () => void run("notes", () => teacherApi.patchBooking(booking.id, { teacher_notes: notes }), "Catatan disimpan.");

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
          {booking.status === "CONFIRMED" ? (
            <LinkButton href={consultationSessionHref(booking.id)} icon="chat">
              Buka sesi konsultasi
            </LinkButton>
          ) : null}
          {a.canAccept ? <Button onClick={accept}>Terima</Button> : null}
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
            ...(booking.status === "CONFIRMED" ? [{ label: "Sesi", value: "Chat di TemanTumbuh (mulai 10 menit sebelum jadwal)" }] : []),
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

        {sub === "reschedule" ? (
          <div ref={subForm} className="rounded-md border border-border p-3">
            <TextField
              label="Jadwal baru (WIB)"
              required
              type="datetime-local"
              value={startLocal}
              min={`${jakartaDateString()}T00:00`}
              max={`${bookingMaxDate()}T23:59`}
              error={errors.start_at}
              onChange={(e) => setStartLocal(e.target.value)}
              hint={`Waktu Asia/Jakarta. Paling lambat ${formatDate(bookingMaxDate())}.`}
            />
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
