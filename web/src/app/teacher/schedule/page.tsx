"use client";

import { useState } from "react";
import { normalizeRules, teacherApi } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { AvailabilityRule, ConsultationChannel, Service } from "@/lib/api/types";
import { availabilitySchema } from "@/lib/validation/availability";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { WEEKDAYS_ID } from "@/lib/format";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { SelectField, TextField } from "@/components/ui/field";
import { useToast } from "@/components/ui/toast";
import { SrOnly } from "@/components/ui/sr-only";

const HOURS = Array.from({ length: 16 }, (_, i) => i + 6); // 06:00–21:00
const DISPLAY_ORDER = [1, 2, 3, 4, 5, 6, 0]; // Senin … Minggu
const MONTH_NAMES_ID = [
  "Januari",
  "Februari",
  "Maret",
  "April",
  "Mei",
  "Juni",
  "Juli",
  "Agustus",
  "September",
  "Oktober",
  "November",
  "Desember",
];

const CHANNEL_OPTIONS: { value: ConsultationChannel; label: string }[] = [
  { value: "BOTH", label: "Chat & Video Call (VC)" },
  { value: "CHAT", label: "Chat Online saja" },
  { value: "VIDEO_CALL", label: "Video Call (VC) saja" },
];

const toMin = (t: string) => {
  const [h, m] = t.split(":").map(Number);
  return h * 60 + m;
};

const formatYMD = (d: Date) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

type IndexedRule = { r: AvailabilityRule; i: number };

function dateSpecificRules(rules: AvailabilityRule[], dateStr: string): IndexedRule[] {
  return rules
    .map((r, i) => ({ r, i }))
    .filter(({ r }) => r.specific_date === dateStr)
    .sort((a, b) => a.r.start_time.localeCompare(b.r.start_time));
}

type Coverage = "none" | "partial" | "full";

function hourCoverageOf(items: AvailabilityRule[], hour: number): Coverage {
  const from = hour * 60;
  const to = from + 60;
  const parts = items
    .map((r) => [Math.max(from, toMin(r.start_time)), Math.min(to, toMin(r.end_time))] as const)
    .filter(([s, e]) => e > s)
    .sort((a, b) => a[0] - b[0]);
  if (parts.length === 0) return "none";
  let minutes = 0;
  let end = from;
  for (const [s, e] of parts) {
    if (e <= end) continue;
    minutes += e - Math.max(s, end);
    end = e;
  }
  return minutes >= 60 ? "full" : "partial";
}

function PricingSection({ services, onSaved }: { services: Service[]; onSaved: () => void }) {
  const toast = useToast();
  const chatSvc = services.find((s) => s.channel === "CHAT") ?? services.find((s) => /chat/i.test(s.title));
  const vcSvc = services.find((s) => s.channel === "VIDEO_CALL") ?? services.find((s) => /video|vc/i.test(s.title));

  const [chatPrice, setChatPrice] = useState(String(chatSvc?.price ?? 50000));
  const [chatMin, setChatMin] = useState(String(chatSvc?.duration_minutes ?? 30));
  const [vcPrice, setVcPrice] = useState(String(vcSvc?.price ?? 100000));
  const [vcMin, setVcMin] = useState(String(vcSvc?.duration_minutes ?? 60));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const dirty =
    chatPrice !== String(chatSvc?.price ?? 50000) ||
    chatMin !== String(chatSvc?.duration_minutes ?? 30) ||
    vcPrice !== String(vcSvc?.price ?? 100000) ||
    vcMin !== String(vcSvc?.duration_minutes ?? 60) ||
    !chatSvc ||
    !vcSvc;

  const savePricing = async () => {
    const cp = Number(chatPrice);
    const cm = Number(chatMin);
    const vp = Number(vcPrice);
    const vm = Number(vcMin);
    if (!Number.isFinite(cp) || cp < 1000 || !Number.isFinite(vp) || vp < 1000) {
      setError("Harga minimal Rp 1.000 untuk Chat dan Video Call.");
      return;
    }
    if (!Number.isFinite(cm) || cm < 15 || cm > 180 || !Number.isFinite(vm) || vm < 15 || vm > 180) {
      setError("Durasi sesi harus antara 15 sampai 180 menit.");
      return;
    }
    setError(null);
    setBusy(true);
    try {
      if (chatSvc) {
        await teacherApi.updateService(chatSvc.id, { price: cp, duration_minutes: cm, channel: "CHAT", is_active: true });
      } else {
        await teacherApi.createService({
          title: "Konsultasi Chat Online",
          description: "Sesi konsultasi online via chat di dalam aplikasi TemanTumbuh.",
          duration_minutes: cm,
          price: cp,
          channel: "CHAT",
        });
      }
      if (vcSvc) {
        await teacherApi.updateService(vcSvc.id, { price: vp, duration_minutes: vm, channel: "VIDEO_CALL", is_active: true });
      } else {
        await teacherApi.createService({
          title: "Konsultasi Video Call (VC)",
          description: "Sesi konsultasi online via video call di dalam aplikasi TemanTumbuh.",
          duration_minutes: vm,
          price: vp,
          channel: "VIDEO_CALL",
        });
      }
      toast.success("Tarif konsultasi Chat & Video Call disimpan.");
      onSaved();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card
      title="Tarif Konsultasi Online (Di Dalam Aplikasi)"
      actions={
        <Button type="button" size="sm" loading={busy} disabledReason={dirty ? undefined : "Tarif sudah tersimpan."} onClick={savePricing}>
          Simpan Tarif
        </Button>
      }
    >
      <p className="mb-3 text-sm text-muted">
        Tentukan biaya dan durasi konsultasi Anda sebelum mengatur jadwal. Semua konsultasi dilakukan secara online di aplikasi melalui{" "}
        <strong>Chat</strong> atau <strong>Video Call (VC)</strong> (tanpa kunjungan ke rumah).
      </p>
      {error ? (
        <div className="mb-3">
          <Banner tone="error">{error}</Banner>
        </div>
      ) : null}
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        <div className="rounded-lg border border-border bg-surface-variant/30 p-3.5">
          <p className="mb-2 text-sm font-semibold text-on-surface">Konsultasi Chat Online</p>
          <div className="grid grid-cols-2 gap-3">
            <TextField
              label="Harga Chat (Rp)"
              inputMode="numeric"
              value={chatPrice}
              onChange={(e) => setChatPrice(e.target.value.replace(/\D/g, ""))}
            />
            <TextField
              label="Durasi (menit)"
              inputMode="numeric"
              value={chatMin}
              onChange={(e) => setChatMin(e.target.value.replace(/\D/g, ""))}
            />
          </div>
        </div>
        <div className="rounded-lg border border-border bg-surface-variant/30 p-3.5">
          <p className="mb-2 text-sm font-semibold text-on-surface">Konsultasi Video Call (VC)</p>
          <div className="grid grid-cols-2 gap-3">
            <TextField
              label="Harga VC (Rp)"
              inputMode="numeric"
              value={vcPrice}
              onChange={(e) => setVcPrice(e.target.value.replace(/\D/g, ""))}
            />
            <TextField
              label="Durasi (menit)"
              inputMode="numeric"
              value={vcMin}
              onChange={(e) => setVcMin(e.target.value.replace(/\D/g, ""))}
            />
          </div>
        </div>
      </div>
    </Card>
  );
}

function DateCalendarEditor({
  rules,
  setRules,
}: {
  rules: AvailabilityRule[];
  setRules: React.Dispatch<React.SetStateAction<AvailabilityRule[]>>;
}) {
  const toast = useToast();
  const today = new Date();
  const [monthOffset, setMonthOffset] = useState(0);
  const [selectedDate, setSelectedDate] = useState<Date>(() => new Date(today.getFullYear(), today.getMonth(), today.getDate()));
  const [defaultChannel, setDefaultChannel] = useState<ConsultationChannel>("BOTH");

  const viewDate = new Date(today.getFullYear(), today.getMonth() + monthOffset, 1);
  const year = viewDate.getFullYear();
  const month = viewDate.getMonth();
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const firstMondayOffset = (new Date(year, month, 1).getDay() + 6) % 7;

  const selectedDateStr = formatYMD(selectedDate);
  const selectedWeekday = selectedDate.getDay();
  const selectedLabel = `${WEEKDAYS_ID[selectedWeekday]}, ${selectedDate.getDate()} ${MONTH_NAMES_ID[selectedDate.getMonth()]} ${selectedDate.getFullYear()}`;
  const dayRules = dateSpecificRules(rules, selectedDateStr);
  const weeklyCount = rules.filter((r) => !r.specific_date).length;

  const addForSelectedDate = (hour: number) => {
    const start = `${String(hour).padStart(2, "0")}:00`;
    const end = `${String(Math.min(hour + 1, 23)).padStart(2, "0")}:00`;
    setRules((prev) => [
      ...prev,
      { weekday: selectedWeekday, specific_date: selectedDateStr, start_time: start, end_time: end, channel: defaultChannel },
    ]);
  };

  const updateRule = (ruleIndex: number, patch: Partial<AvailabilityRule>) => {
    setRules((prev) => prev.map((r, k) => (k === ruleIndex ? { ...r, ...patch } : r)));
  };

  const removeRule = (ruleIndex: number) => {
    setRules((prev) => prev.filter((_, k) => k !== ruleIndex));
  };

  const applyToMonths = (months: 1 | 3) => {
    const template = dayRules.map(({ r }) => ({
      start_time: r.start_time,
      end_time: r.end_time,
      channel: (r.channel ?? "BOTH") as ConsultationChannel,
    }));
    if (template.length === 0) {
      toast.show("Tambahkan minimal 1 jam konsultasi pada tanggal ini terlebih dahulu.", "info");
      return;
    }
    const weeks = months === 1 ? 4 : 12;
    const targetDates = new Set<string>();
    const newEntries: AvailabilityRule[] = [];
    for (let w = 0; w <= weeks; w++) {
      const d = new Date(selectedDate.getFullYear(), selectedDate.getMonth(), selectedDate.getDate() + w * 7);
      const ymd = formatYMD(d);
      targetDates.add(ymd);
      for (const slot of template) {
        newEntries.push({
          weekday: d.getDay(),
          specific_date: ymd,
          start_time: slot.start_time,
          end_time: slot.end_time,
          channel: slot.channel,
        });
      }
    }
    // Replace any existing date-specific rules on targetDates AND remove recurring weekly rules
    // for this weekday so the schedule only applies for the chosen 1 or 3 months, not forever.
    setRules((prev) => [
      ...prev.filter((r) => !(r.specific_date && targetDates.has(r.specific_date)) && !(!r.specific_date && r.weekday === selectedWeekday)),
      ...newEntries,
    ]);
    toast.success(`Jadwal ${WEEKDAYS_ID[selectedWeekday]} diterapkan untuk ${months} bulan ke depan (${targetDates.size} tanggal). Anda tetap bisa edit manual per tanggal.`);
  };

  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-[340px_1fr]">
      <Card
        title={`${MONTH_NAMES_ID[month]} ${year}`}
        actions={
          <div className="flex items-center gap-1">
            <Button type="button" size="sm" variant="secondary" icon="chevronLeft" onClick={() => setMonthOffset((m) => m - 1)}>
              <SrOnly>Bulan sebelumnya</SrOnly>
            </Button>
            <Button type="button" size="sm" variant="secondary" icon="chevronRight" onClick={() => setMonthOffset((m) => m + 1)}>
              <SrOnly>Bulan berikutnya</SrOnly>
            </Button>
          </div>
        }
      >
        <div className="grid grid-cols-7 gap-1 text-center text-xs font-semibold text-muted">
          {["Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"].map((d) => (
            <div key={d} className="py-1">
              {d}
            </div>
          ))}
        </div>
        <div className="mt-1 grid grid-cols-7 gap-1">
          {Array.from({ length: firstMondayOffset }, (_, i) => (
            <div key={`pad-${i}`} />
          ))}
          {Array.from({ length: daysInMonth }, (_, idx) => {
            const day = idx + 1;
            const date = new Date(year, month, day);
            const ymd = formatYMD(date);
            const isSelected = ymd === selectedDateStr;
            const hasSlots = dateSpecificRules(rules, ymd).length > 0;
            return (
              <button
                key={day}
                type="button"
                onClick={() => setSelectedDate(date)}
                className={`flex h-11 flex-col items-center justify-center rounded-lg border text-sm font-medium transition-colors ${
                  isSelected
                    ? "border-primary bg-primary text-on-primary"
                    : hasSlots
                      ? "border-border bg-secondary-container/60 text-on-secondary-container hover:bg-secondary-container"
                      : "border-transparent hover:bg-surface-variant"
                }`}
              >
                <span>{day}</span>
                {hasSlots ? (
                  <span className={`mt-0.5 size-1.5 rounded-full ${isSelected ? "bg-on-primary" : "bg-primary"}`} aria-hidden="true" />
                ) : null}
              </button>
            );
          })}
        </div>
        <p className="mt-3 text-xs text-muted">
          Pilih tanggal untuk mengatur jam dan layanan (Chat / Video Call). Titik hijau menandakan tanggal sudah memiliki jam tersedia.
        </p>
      </Card>

      <Card
        title={selectedLabel}
        actions={
          <Button type="button" size="sm" variant="secondary" icon="plus" onClick={() => addForSelectedDate(9)}>
            Tambah Jam
          </Button>
        }
      >
        <div className="space-y-4">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-[220px_1fr]">
            <SelectField
              label="Layanan saat tambah cepat"
              value={defaultChannel}
              options={CHANNEL_OPTIONS}
              onChange={(e) => setDefaultChannel(e.target.value as ConsultationChannel)}
            />
            <div>
              <p className="mb-1.5 text-xs font-medium text-muted">Tambah cepat per jam (WIB):</p>
              <div className="flex flex-wrap gap-1.5">
                {HOURS.map((h) => {
                  const cov = hourCoverageOf(
                    dayRules.map((d) => d.r),
                    h,
                  );
                  const label = `${String(h).padStart(2, "0")}:00`;
                  return (
                    <button
                      key={h}
                      type="button"
                      disabled={cov !== "none"}
                      onClick={() => addForSelectedDate(h)}
                      className={`rounded-md border px-2.5 py-1 text-xs font-medium tabular-nums transition-colors ${
                        cov === "full"
                          ? "border-primary/30 bg-secondary-container text-on-secondary-container opacity-75"
                          : cov === "partial"
                            ? "border-dashed border-on-secondary-container text-on-secondary-container opacity-75"
                            : "border-border bg-surface hover:bg-surface-variant"
                      }`}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="border-t border-border pt-3">
            {weeklyCount > 0 ? (
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2 rounded-md border border-border bg-surface-variant/40 px-3 py-2 text-xs text-muted">
                <span>Anda memiliki {weeklyCount} aturan di mode Mingguan (Otomatis).</span>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  onClick={() => setRules((prev) => prev.filter((r) => Boolean(r.specific_date)))}
                >
                  Hapus aturan mingguan
                </Button>
              </div>
            ) : null}
            {dayRules.length === 0 ? (
              <p className="text-sm text-muted">Belum ada jam konsultasi untuk tanggal ini. Ketuk jam di atas atau klik Tambah Jam.</p>
            ) : (
              <ul className="space-y-2.5">
                {dayRules.map(({ r, i }) => (
                  <li key={i} className="grid grid-cols-1 items-end gap-2 rounded-md border border-border p-2.5 sm:grid-cols-[1fr_1fr_1.3fr_auto]">
                    <TextField
                      label="Mulai"
                      type="time"
                      step={900}
                      value={r.start_time}
                      onChange={(e) => updateRule(i, { start_time: e.target.value.slice(0, 5) })}
                    />
                    <TextField
                      label="Selesai"
                      type="time"
                      step={900}
                      value={r.end_time}
                      onChange={(e) => updateRule(i, { end_time: e.target.value.slice(0, 5) })}
                    />
                    <SelectField
                      label="Layanan tersedia"
                      value={r.channel ?? "BOTH"}
                      options={CHANNEL_OPTIONS}
                      onChange={(e) => updateRule(i, { channel: e.target.value as ConsultationChannel })}
                    />
                    <Button type="button" variant="ghost" icon="trash" onClick={() => removeRule(i)}>
                      Hapus
                    </Button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border bg-surface-variant/40 p-3">
            <p className="text-xs text-muted">
              Terapkan jam tanggal ini ke semua hari <strong>{WEEKDAYS_ID[selectedWeekday]}</strong> secara otomatis:
            </p>
            <div className="flex flex-wrap gap-2">
              <Button type="button" size="sm" variant="secondary" onClick={() => applyToMonths(1)}>
                Terapkan 1 Bulan
              </Button>
              <Button type="button" size="sm" variant="secondary" onClick={() => applyToMonths(3)}>
                Terapkan 3 Bulan
              </Button>
            </div>
          </div>
        </div>
      </Card>
    </div>
  );
}

function WeeklyEditor({
  rules,
  setRules,
  errors,
}: {
  rules: AvailabilityRule[];
  setRules: React.Dispatch<React.SetStateAction<AvailabilityRule[]>>;
  errors: FieldErrors;
}) {
  const [selectedDay, setSelectedDay] = useState(1);
  const weeklyRules = rules
    .map((r, i) => ({ r, i }))
    .filter(({ r }) => !r.specific_date && r.weekday === selectedDay)
    .sort((a, b) => a.r.start_time.localeCompare(b.r.start_time));

  const addWeekly = (hour = 9) => {
    setRules((prev) => [
      ...prev,
      {
        weekday: selectedDay,
        specific_date: null,
        start_time: `${String(hour).padStart(2, "0")}:00`,
        end_time: `${String(Math.min(hour + 1, 23)).padStart(2, "0")}:00`,
        channel: "BOTH",
      },
    ]);
  };

  return (
    <Card
      title="Jadwal Mingguan Otomatis (Berulang Setiap Minggu)"
      actions={
        <Button type="button" size="sm" variant="secondary" icon="plus" onClick={() => addWeekly(9)}>
          Tambah Jam {WEEKDAYS_ID[selectedDay]}
        </Button>
      }
    >
      <p className="mb-3 text-sm text-muted">
        Aturan mingguan berlaku otomatis untuk hari yang sama setiap minggu (kecuali jika tanggal tertentu sudah diatur manual di Kalender Tanggal).
      </p>
      <div className="mb-4 flex flex-wrap gap-1.5">
        {DISPLAY_ORDER.map((d) => {
          const count = rules.filter((r) => !r.specific_date && r.weekday === d).length;
          const active = d === selectedDay;
          return (
            <button
              key={d}
              type="button"
              onClick={() => setSelectedDay(d)}
              className={`rounded-lg border px-3 py-1.5 text-sm font-medium transition-colors ${
                active
                  ? "border-primary bg-primary text-on-primary"
                  : count > 0
                    ? "border-border bg-secondary-container/60 text-on-secondary-container"
                    : "border-border bg-surface hover:bg-surface-variant"
              }`}
            >
              {WEEKDAYS_ID[d]} {count > 0 ? `(${count})` : ""}
            </button>
          );
        })}
      </div>

      {weeklyRules.length === 0 ? (
        <p className="text-sm text-muted">Belum ada jadwal mingguan untuk hari {WEEKDAYS_ID[selectedDay]}.</p>
      ) : (
        <ul className="space-y-2.5">
          {weeklyRules.map(({ r, i }) => (
            <li key={i} className="grid grid-cols-1 items-end gap-3 rounded-md border border-border p-3 sm:grid-cols-[1fr_1fr_1.3fr_auto]">
              <TextField
                label="Mulai"
                type="time"
                step={900}
                value={r.start_time}
                error={errors[`rules.${i}.start_time`]}
                onChange={(e) => setRules((rs) => rs.map((x, k) => (k === i ? { ...x, start_time: e.target.value.slice(0, 5) } : x)))}
              />
              <TextField
                label="Selesai"
                type="time"
                step={900}
                value={r.end_time}
                error={errors[`rules.${i}.end_time`]}
                onChange={(e) => setRules((rs) => rs.map((x, k) => (k === i ? { ...x, end_time: e.target.value.slice(0, 5) } : x)))}
              />
              <SelectField
                label="Layanan tersedia"
                value={r.channel ?? "BOTH"}
                options={CHANNEL_OPTIONS}
                onChange={(e) =>
                  setRules((rs) => rs.map((x, k) => (k === i ? { ...x, channel: e.target.value as ConsultationChannel } : x)))
                }
              />
              <Button type="button" variant="ghost" icon="trash" onClick={() => setRules((rs) => rs.filter((_, k) => k !== i))}>
                Hapus<SrOnly>aturan {WEEKDAYS_ID[r.weekday]} {r.start_time}</SrOnly>
              </Button>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function Editor({ initial, services, onSaved }: { initial: AvailabilityRule[]; services: Service[]; onSaved: () => void }) {
  const toast = useToast();
  const [rules, setRules] = useState<AvailabilityRule[]>(initial.map((r) => ({ ...r, channel: r.channel ?? "BOTH" })));
  const [errors, setErrors] = useState<FieldErrors>({});
  const [busy, setBusy] = useState(false);
  const [view, setView] = useState<"calendar" | "weekly">("calendar");
  const dirty = JSON.stringify(rules) !== JSON.stringify(initial.map((r) => ({ ...r, channel: r.channel ?? "BOTH" })));

  const save = async () => {
    const r = safeParseForm(availabilitySchema, { rules });
    if (!r.ok) {
      setErrors(r.errors);
      toast.error(Object.values(r.errors)[0] ?? "Periksa kembali jadwal yang Anda masukkan.");
      return;
    }
    setErrors({});
    setBusy(true);
    try {
      await teacherApi.saveAvailability(r.data.rules);
      toast.success("Ketersediaan disimpan.");
      onSaved();
    } catch (e) {
      setErrors(serverFieldErrors(e) ?? {});
      toast.error(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-5">
      <PricingSection services={services} onSaved={onSaved} />

      <Tabs
        id="schedule-view"
        label="Mode jadwal"
        value={view}
        onChange={setView}
        tabs={[
          { value: "calendar", label: "Kalender Tanggal" },
          { value: "weekly", label: "Mingguan (Otomatis)" },
        ]}
      />
      {errors.rules || errors.form ? <Banner tone="error">{errors.rules ?? errors.form}</Banner> : null}
      <TabPanel tabsId="schedule-view" value={view}>
        {view === "calendar" ? (
          <DateCalendarEditor rules={rules} setRules={setRules} />
        ) : (
          <WeeklyEditor rules={rules} setRules={setRules} errors={errors} />
        )}
      </TabPanel>

      <div className="sticky bottom-0 z-10 -mx-4 flex flex-wrap items-center justify-end gap-2 border-t border-border bg-surface/95 px-4 py-3 shadow-2 backdrop-blur sm:mx-0 sm:rounded-lg sm:border-0 sm:px-3">
        {dirty ? (
          <span className="mr-auto text-sm text-warning" role="status">
            Ada perubahan yang belum disimpan.
          </span>
        ) : null}
        <Button variant="secondary" disabledReason={dirty ? undefined : "Tidak ada perubahan."} onClick={() => setRules(initial.map((r) => ({ ...r, channel: r.channel ?? "BOTH" })))}>
          Batalkan Perubahan
        </Button>
        <Button loading={busy} disabledReason={dirty ? undefined : "Tidak ada perubahan."} onClick={save}>
          Simpan Ketersediaan
        </Button>
      </div>
    </div>
  );
}

export default function TeacherSchedulePage() {
  const state = useApi(async (s) => {
    const [avail, svcs] = await Promise.all([
      teacherApi.availability(s),
      teacherApi.services(s).catch(() => [] as Service[]),
    ]);
    return { rules: normalizeRules(avail), services: svcs ?? [] };
  }, []);
  return (
    <>
      <PageHeader
        title="Jadwal & Tarif Konsultasi"
        description="Atur biaya layanan Chat & Video Call (VC) serta jam ketersediaan konsultasi Anda (WIB)."
      />
      <AsyncView state={state}>
        {({ rules, services }) => <Editor key={JSON.stringify({ rules, services })} initial={rules} services={services} onSaved={state.reload} />}
      </AsyncView>
    </>
  );
}
