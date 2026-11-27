"use client";

import { useRef, useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { Service } from "@/lib/api/types";
import { serviceSchema } from "@/lib/validation/forms";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { formatIDR } from "@/lib/format";
import { useMe } from "@/components/shell/app-shell";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Dialog } from "@/components/ui/dialog";
import { TextArea, TextField, focusFirstInvalid } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { useToast } from "@/components/ui/toast";
import { SrOnly } from "@/components/ui/sr-only";

function ServiceDialog({ service, open, onClose, onSaved }: { service: Service | null; open: boolean; onClose: () => void; onSaved: () => void }) {
  const toast = useToast();
  const [v, setV] = useState({
    title: service?.title ?? "",
    description: service?.description ?? "",
    duration_minutes: String(service?.duration_minutes ?? 60),
    price: String(service?.price ?? 0),
  });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [busy, setBusy] = useState(false);
  const fields = useRef<HTMLDivElement>(null);

  const save = async () => {
    const r = safeParseForm(serviceSchema, v);
    if (!r.ok) {
      setErrors(r.errors);
      focusFirstInvalid(fields.current);
      return;
    }
    setBusy(true);
    try {
      if (service) await teacherApi.updateService(service.id, r.data);
      else await teacherApi.createService(r.data);
      toast.success(service ? "Layanan diperbarui." : "Layanan dibuat.");
      onSaved();
      onClose();
    } catch (e) {
      const fe = serverFieldErrors(e);
      setErrors(fe ?? { form: errorMessage(e) });
      if (fe) focusFirstInvalid(fields.current);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={onClose}
      title={service ? "Ubah layanan" : "Tambah layanan"}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Batal
          </Button>
          <Button loading={busy} onClick={save}>
            Simpan
          </Button>
        </>
      }
    >
      <div ref={fields} className="flex flex-col gap-4">
        {errors.form ? (
          <p role="alert" className="rounded-md bg-error-container px-3 py-2 text-sm text-on-error-container">
            {errors.form}
          </p>
        ) : null}
        <TextField label="Judul layanan" required value={v.title} error={errors.title} onChange={(e) => setV({ ...v, title: e.target.value })} />
        <TextArea label="Deskripsi" value={v.description} error={errors.description} maxLength={2000} onChange={(e) => setV({ ...v, description: e.target.value })} />
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField label="Durasi (menit)" required inputMode="numeric" value={v.duration_minutes} error={errors.duration_minutes} hint="15–180 menit." onChange={(e) => setV({ ...v, duration_minutes: e.target.value.replace(/\D/g, "") })} />
          <TextField label="Harga (Rp)" required inputMode="numeric" value={v.price} error={errors.price} onChange={(e) => setV({ ...v, price: e.target.value.replace(/\D/g, "") })} />
        </div>
      </div>
    </Dialog>
  );
}

export function ServicesPanel() {
  const me = useMe();
  const toast = useToast();
  const state = useApi((s) => teacherApi.services(s), []);
  const [editing, setEditing] = useState<{ service: Service | null; key: number } | null>(null);
  const [toggling, setToggling] = useState<string | null>(null);
  const verified = me?.teacher_profile?.verification_status === "VERIFIED";
  const notVerifiedReason = verified ? undefined : "Akun harus terverifikasi admin sebelum membuat layanan.";

  const toggle = async (s: Service) => {
    setToggling(s.id);
    try {
      await teacherApi.updateService(s.id, { is_active: !s.is_active });
      toast.success(s.is_active ? "Layanan dinonaktifkan." : "Layanan diaktifkan.");
      state.reload();
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setToggling(null);
    }
  };

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-[72ch] text-sm text-muted">Layanan aktif dapat dipesan orang tua sesuai jadwal ketersediaan kamu. Harga dan durasi berlaku untuk pesanan baru.</p>
        <Button icon="plus" disabledReason={notVerifiedReason} onClick={() => setEditing({ service: null, key: Date.now() })}>
          Tambah Layanan
        </Button>
      </div>
      <AsyncView
        state={state}
        isEmpty={(d) => d.length === 0}
        empty={<EmptyState icon="chat" title="Belum ada layanan konsultasi" description={verified ? "Tambahkan layanan agar orang tua bisa memesan jadwal konsultasi." : "Layanan dapat dibuat setelah akun kamu terverifikasi admin."} />}
      >
        {(d) => (
          <DataTable<Service>
            caption="Layanan konsultasi"
            rows={d}
            rowKey={(s) => s.id}
            columns={[
              { key: "t", header: "Layanan", cell: (s) => <span className="font-semibold">{s.title}</span> },
              { key: "d", header: "Durasi", align: "right", cell: (s) => `${s.duration_minutes} menit` },
              { key: "p", header: "Harga", align: "right", cell: (s) => formatIDR(s.price) },
              {
                key: "s",
                header: "Status",
                cell: (s) =>
                  s.is_suspended ? (
                    <Badge tone="error" icon="block">
                      Ditangguhkan admin
                    </Badge>
                  ) : s.is_active ? (
                    <Badge tone="success" icon="check">
                      Aktif
                    </Badge>
                  ) : (
                    <Badge tone="neutral" icon="block">
                      Nonaktif
                    </Badge>
                  ),
              },
              {
                key: "a",
                header: "Aksi",
                cell: (s) => (
                  <div className="flex flex-wrap gap-1">
                    <Button size="sm" variant="ghost" onClick={() => setEditing({ service: s, key: Date.now() })}>
                      Ubah<SrOnly>{s.title}</SrOnly>
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      loading={toggling === s.id}
                      disabledReason={s.is_suspended ? "Layanan ditangguhkan admin." : undefined}
                      onClick={() => toggle(s)}
                    >
                      {s.is_active ? "Nonaktifkan" : "Aktifkan"}
                      <SrOnly>{s.title}</SrOnly>
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        )}
      </AsyncView>
      {editing ? <ServiceDialog key={editing.key} open service={editing.service} onClose={() => setEditing(null)} onSaved={state.reload} /> : null}
    </div>
  );
}
