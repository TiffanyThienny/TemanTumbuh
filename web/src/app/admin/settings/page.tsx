"use client";

import { useState, type FormEvent } from "react";
import { adminApi } from "@/lib/api/admin";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { PlatformSettings, SimulationKind, SimulationLabel } from "@/lib/api/types";
import { formatBps, formatNumber } from "@/lib/format";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { DefinitionList, PageHeader } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { Badge, SimulationBadge, SIMULATION_EXPLANATION } from "@/components/ui/badge";
import { Checkbox, SelectField, TextField, Toggle } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { ActiveBadge, ConfiguredBadge, DependencyBadge, FormError, Section } from "@/components/admin/common";
import { FormDialog } from "@/components/admin/form-dialog";
import { SrOnly } from "@/components/ui/sr-only";

const KIND_LABEL: Record<SimulationKind, string> = { GESTURE: "Gestur jari", OBJECT: "Benda" };
/** Gesture labels map to number content (finger count); object labels map to object content. */
const KIND_CATEGORY: Record<SimulationKind, "NUMBER" | "OBJECT"> = { GESTURE: "NUMBER", OBJECT: "OBJECT" };

/** "12,5" / "12.5" → 1250 bps; undefined when invalid. */
function percentToBps(v: string): number | undefined {
  const s = v.trim().replace(",", ".");
  if (!/^\d{1,3}(\.\d{1,2})?$/.test(s)) return undefined;
  const bps = Math.round(Number(s) * 100);
  return bps >= 0 && bps <= 10000 ? bps : undefined;
}

function bpsToPercentInput(bps: number): string {
  return String(bps / 100).replace(".", ",");
}

function PlatformForm({ settings, onSaved }: { settings: PlatformSettings; onSaved: (s: PlatformSettings) => void }) {
  const toast = useToast();
  const confirm = useConfirm();
  const [rate, setRate] = useState(() => bpsToPercentInput(settings.commission_rate_bps));
  const [hold, setHold] = useState(() => String(settings.booking_hold_minutes));
  const [errors, setErrors] = useState<{ rate?: string; hold?: string }>({});
  const [busy, setBusy] = useState(false);
  const [submitError, setSubmitError] = useState<string>();

  const save = async (body: PlatformSettings) => {
    const saved = await adminApi.saveSettings(body);
    toast.success("Pengaturan disimpan.");
    onSaved(saved ?? body);
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const bps = percentToBps(rate);
    const minutes = /^\d+$/.test(hold.trim()) ? Number(hold.trim()) : NaN;
    const errs: typeof errors = {};
    if (bps === undefined) errs.rate = "Masukkan persentase 0–100, maksimal 2 desimal.";
    if (!Number.isInteger(minutes) || minutes < 1 || minutes > 1440) errs.hold = "Masukkan 1–1440 menit.";
    setErrors(errs);
    if (errs.rate || errs.hold) return;
    const body: PlatformSettings = { ...settings, commission_rate_bps: bps as number, booking_hold_minutes: minutes };
    if (body.commission_rate_bps !== settings.commission_rate_bps) {
      confirm.open({
        title: "Ubah komisi platform?",
        description: `Komisi berubah dari ${formatBps(settings.commission_rate_bps)} menjadi ${formatBps(body.commission_rate_bps)}. Perubahan berlaku untuk transaksi baru; komisi yang sudah tercatat tidak berubah.`,
        confirmLabel: "Ubah komisi",
        onConfirm: () => save(body),
      });
      return;
    }
    setBusy(true);
    setSubmitError(undefined);
    try {
      await save(body);
    } catch (err) {
      setSubmitError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Section title="Platform" description="Komisi platform dan batas waktu penahanan jadwal booking.">
      <form noValidate onSubmit={submit} className="space-y-4">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField
            label="Komisi platform (%)"
            required
            inputMode="decimal"
            value={rate}
            error={errors.rate}
            hint={`Saat ini ${formatBps(settings.commission_rate_bps)}. Disimpan dalam basis poin.`}
            onChange={(e) => {
              setRate(e.target.value);
              setErrors((x) => ({ ...x, rate: undefined }));
            }}
          />
          <TextField
            label="Waktu tahan booking (menit)"
            required
            type="number"
            inputMode="numeric"
            min={1}
            max={1440}
            value={hold}
            error={errors.hold}
            hint="Lama slot ditahan sambil menunggu pembayaran."
            onChange={(e) => {
              setHold(e.target.value);
              setErrors((x) => ({ ...x, hold: undefined }));
            }}
          />
        </div>
        <FormError message={submitError} />
        <div className="flex justify-end">
          <Button type="submit" loading={busy}>
            Simpan Pengaturan
          </Button>
        </div>
      </form>
      {confirm.element}
    </Section>
  );
}

function IntegrationsSection() {
  const state = useApi((s) => adminApi.integrations(s), []);
  return (
    <Section title="Integrasi" description="Status konfigurasi layanan pihak ketiga. Kunci rahasia tidak pernah ditampilkan.">
      <AsyncView state={state} rows={3}>
        {(i) => (
          <DefinitionList
            items={[
              {
                label: "Midtrans",
                value: (
                  <span className="flex flex-wrap items-center gap-2">
                    <ConfiguredBadge configured={i.midtrans?.configured ?? false} />
                    {i.midtrans?.configured ? <Badge tone={i.midtrans.is_production ? "success" : "warning"}>{i.midtrans.is_production ? "Produksi" : "Sandbox"}</Badge> : null}
                  </span>
                ),
              },
              { label: "Push (FCM)", value: <ConfiguredBadge configured={i.fcm?.configured ?? false} /> },
              { label: "Email", value: <ConfiguredBadge configured={i.email?.configured ?? false} /> },
              { label: "Redis", value: i.redis === "not_configured" ? <ConfiguredBadge configured={false} /> : <DependencyBadge value={i.redis} /> },
              { label: "MongoDB", value: i.mongo === "not_configured" ? <ConfiguredBadge configured={false} /> : <DependencyBadge value={i.mongo} /> },
            ]}
          />
        )}
      </AsyncView>
    </Section>
  );
}

function SimulationToggles({ settings, onSaved }: { settings: PlatformSettings; onSaved: (s: PlatformSettings) => void }) {
  const toast = useToast();
  const [busy, setBusy] = useState<string | null>(null);
  const toggle = async (key: "gesture_simulation_enabled" | "object_simulation_enabled", value: boolean) => {
    setBusy(key);
    try {
      const body = { ...settings, [key]: value };
      const saved = await adminApi.saveSettings(body);
      onSaved(saved ?? body);
      toast.success(`Simulasi ${key.startsWith("gesture") ? "gestur" : "benda"} ${value ? "diaktifkan" : "dinonaktifkan"}.`);
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setBusy(null);
    }
  };
  return (
    <div className="space-y-4">
      <Toggle
        label="Simulasi gestur jari (dihentikan bertahap)"
        description="Fitur gestur tidak dikembangkan lagi dan akan dihapus. Hasilnya disimulasikan, bukan dikenali AI."
        checked={settings.gesture_simulation_enabled}
        loading={busy === "gesture_simulation_enabled"}
        disabled={busy !== null && busy !== "gesture_simulation_enabled"}
        onChange={(v) => toggle("gesture_simulation_enabled", v)}
      />
      <Toggle
        label="Simulasi pengenalan benda"
        description="Orang tua mengarahkan kamera (pratinjau saja, tanpa memotret) ke benda bersama anak; hasilnya disimulasikan, bukan dikenali AI."
        checked={settings.object_simulation_enabled}
        loading={busy === "object_simulation_enabled"}
        disabled={busy !== null && busy !== "object_simulation_enabled"}
        onChange={(v) => toggle("object_simulation_enabled", v)}
      />
    </div>
  );
}

interface LabelDraft {
  kind: SimulationKind;
  label: string;
  learning_content_id: string;
  is_active: boolean;
}

function SimulationLabels() {
  const toast = useToast();
  const confirm = useConfirm();
  const state = useApi((s) => adminApi.simulationLabels({ page_size: 100 }, s), []);
  const [editing, setEditing] = useState<SimulationLabel | "new" | null>(null);
  const [draft, setDraft] = useState<LabelDraft>({ kind: "GESTURE", label: "", learning_content_id: "", is_active: true });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const contents = useApi((s) => (editing ? adminApi.contents({ category: KIND_CATEGORY[draft.kind] }, s) : Promise.resolve(null)), [editing !== null, draft.kind]);

  const openForm = (l: SimulationLabel | "new") => {
    setEditing(l);
    setErrors({});
    setDraft(
      l === "new"
        ? { kind: "GESTURE", label: "", learning_content_id: "", is_active: true }
        : { kind: l.kind, label: l.label, learning_content_id: l.content?.id ?? l.learning_content_id ?? "", is_active: l.is_active },
    );
  };

  const submit = async () => {
    const e: Record<string, string> = {};
    if (!draft.label.trim()) e.label = "Label wajib diisi.";
    if (!draft.learning_content_id) e.learning_content_id = "Pilih konten belajar.";
    setErrors(e);
    if (Object.keys(e).length) return false;
    const body = { ...draft, label: draft.label.trim() };
    if (editing === "new") {
      await adminApi.createSimulationLabel(body);
      toast.success("Label simulasi dibuat.");
    } else if (editing) {
      await adminApi.updateSimulationLabel(editing.id, body);
      toast.success("Label simulasi diperbarui.");
    }
    state.reload();
    return true;
  };

  return (
    <div>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold">Label simulasi</h3>
        <Button size="sm" icon="plus" onClick={() => openForm("new")}>
          Tambah Label
        </Button>
      </div>
      <AsyncView state={state} rows={3} isEmpty={(d) => d.data.length === 0} empty={<EmptyState icon="science" title="Belum ada label simulasi" description="Tambahkan label untuk menghubungkan hasil simulasi dengan konten belajar." />}>
        {(d) => (
          <DataTable<SimulationLabel>
            caption="Label simulasi"
            rows={d.data}
            rowKey={(l) => l.id}
            columns={[
              { key: "k", header: "Jenis", cell: (l) => KIND_LABEL[l.kind] ?? l.kind },
              { key: "l", header: "Label", cell: (l) => <code>{l.label}</code> },
              {
                key: "c",
                header: "Konten",
                cell: (l) =>
                  l.content ? (
                    <span>
                      {l.content.emoji ? <span aria-hidden="true">{l.content.emoji} </span> : null}
                      {l.content.display}
                    </span>
                  ) : (
                    "–"
                  ),
              },
              { key: "s", header: "Status", cell: (l) => <ActiveBadge active={l.is_active} /> },
              {
                key: "x",
                header: "Aksi",
                cell: (l) => (
                  <div className="flex flex-wrap gap-1">
                    <Button size="sm" variant="ghost" icon="edit" onClick={() => openForm(l)}>
                      Ubah<SrOnly>{l.label}</SrOnly>
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      icon="trash"
                      onClick={() =>
                        confirm.open({
                          title: `Hapus label "${l.label}"?`,
                          description: "Hasil simulasi tidak akan lagi memakai label ini.",
                          confirmLabel: "Hapus",
                          destructive: true,
                          onConfirm: async () => {
                            await adminApi.deleteSimulationLabel(l.id);
                            toast.success("Label dihapus.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Hapus<SrOnly>{l.label}</SrOnly>
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        )}
      </AsyncView>
      <FormDialog open={editing !== null} onClose={() => setEditing(null)} title={editing === "new" ? "Tambah label simulasi" : "Ubah label simulasi"} wide={false} onSubmit={submit} onFieldErrors={setErrors}>
        <SelectField
          label="Jenis"
          required
          value={draft.kind}
          options={(Object.keys(KIND_LABEL) as SimulationKind[]).map((k) => ({ value: k, label: KIND_LABEL[k] }))}
          onChange={(e) => setDraft((d) => ({ ...d, kind: e.target.value as SimulationKind, learning_content_id: "" }))}
        />
        <TextField label="Label" required value={draft.label} error={errors.label} maxLength={100} hint="Mis. three_fingers atau apple." onChange={(e) => { setDraft((d) => ({ ...d, label: e.target.value })); setErrors((x) => ({ ...x, label: "" })); }} />
        {contents.error ? (
          <div className="space-y-2">
            <p role="alert" className="text-sm text-error">
              Gagal memuat konten belajar.
            </p>
            <Button size="sm" variant="secondary" onClick={contents.reload}>
              Coba Lagi
            </Button>
          </div>
        ) : (
          <SelectField
            label="Konten belajar"
            required
            value={draft.learning_content_id}
            error={errors.learning_content_id}
            disabled={contents.loading}
            placeholder={contents.loading ? "Memuat…" : "Pilih konten"}
            options={(contents.data ?? []).map((c) => ({ value: c.id, label: `${c.emoji ? c.emoji + " " : ""}${c.display} (${c.key})` }))}
            onChange={(e) => { setDraft((d) => ({ ...d, learning_content_id: e.target.value })); setErrors((x) => ({ ...x, learning_content_id: "" })); }}
          />
        )}
        <Checkbox label="Aktif" checked={draft.is_active} onChange={(v) => setDraft((d) => ({ ...d, is_active: v }))} />
      </FormDialog>
      {confirm.element}
    </div>
  );
}

function SimulationStatsTable() {
  const state = useApi((s) => adminApi.simulationStats(s), []);
  return (
    <div>
      <h3 className="mb-3 text-sm font-semibold">Statistik simulasi</h3>
      <AsyncView state={state} rows={3}>
        {(st) => {
          const rows = [
            ...Object.entries(st.gesture ?? {}).map(([label, count]) => ({ kind: "GESTURE" as const, label, count })),
            ...Object.entries(st.object ?? {}).map(([label, count]) => ({ kind: "OBJECT" as const, label, count })),
          ].sort((a, b) => b.count - a.count);
          return (
            <>
              <p className="text-sm text-muted">Total hasil simulasi: {formatNumber(st.total)}</p>
              {rows.length ? (
                <DataTable<(typeof rows)[number]>
                  caption="Statistik hasil simulasi per label"
                  rows={rows}
                  rowKey={(r) => `${r.kind}-${r.label}`}
                  columns={[
                    { key: "k", header: "Jenis", cell: (r) => KIND_LABEL[r.kind] },
                    { key: "l", header: "Label", cell: (r) => <code>{r.label}</code> },
                    { key: "c", header: "Jumlah", align: "right", cell: (r) => formatNumber(r.count) },
                  ]}
                />
              ) : (
                <EmptyState icon="chart" title="Belum ada hasil simulasi" description="Jumlah hasil simulasi dari aplikasi orang tua akan tampil di sini." />
              )}
            </>
          );
        }}
      </AsyncView>
    </div>
  );
}

export default function AdminSettingsPage() {
  const state = useApi((s) => adminApi.settings(s), []);
  const [override, setOverride] = useState<PlatformSettings | null>(null);
  return (
    <>
      <PageHeader title="Pengaturan" description="Konfigurasi platform, simulasi AI (mode demo), dan status integrasi. Kunci rahasia tidak pernah ditampilkan." />
      <div className="space-y-6">
        <AsyncView state={state} rows={3}>
          {(loaded) => {
            const settings = override ?? loaded;
            return (
              <>
                <PlatformForm key={`${settings.commission_rate_bps}-${settings.booking_hold_minutes}`} settings={settings} onSaved={setOverride} />
                <Section title="Simulasi AI" badge={<SimulationBadge />} description={`${SIMULATION_EXPLANATION} Fitur ini adalah mode demo tanpa model AI sungguhan.`}>
                  <div className="space-y-6">
                    <SimulationToggles settings={settings} onSaved={setOverride} />
                    <SimulationLabels />
                    <SimulationStatsTable />
                  </div>
                </Section>
              </>
            );
          }}
        </AsyncView>
        <IntegrationsSection />
      </div>
    </>
  );
}
