"use client";

import { useState, type KeyboardEvent } from "react";
import { normalizeRules, teacherApi } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { AvailabilityRule } from "@/lib/api/types";
import { availabilitySchema } from "@/lib/validation/availability";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { WEEKDAYS_ID } from "@/lib/format";
import { AsyncView, Banner } from "@/components/ui/states";
import { Card, PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { SelectField, TextField } from "@/components/ui/field";
import { useToast } from "@/components/ui/toast";
import { SrOnly } from "@/components/ui/sr-only";

const HOURS = Array.from({ length: 16 }, (_, i) => i + 6); // 06:00–21:00 rows
const DISPLAY_ORDER = [1, 2, 3, 4, 5, 6, 0]; // Senin … Minggu

const toMin = (t: string) => {
  const [h, m] = t.split(":").map(Number);
  return h * 60 + m;
};

/** How much of an hour the rules on that weekday cover: none, part of it, or all 60 minutes. */
type Coverage = "none" | "partial" | "full";

function hourCoverage(rules: AvailabilityRule[], weekday: number, hour: number): Coverage {
  const from = hour * 60;
  const to = from + 60;
  const parts = rules
    .filter((r) => r.weekday === weekday)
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

const CELL_TEXT: Record<Coverage, { label: string; text: string | null }> = {
  full: { label: "tersedia", text: "Tersedia" },
  partial: { label: "sebagian tersedia", text: "Sebagian" },
  none: { label: "tidak tersedia", text: null },
};

function WeekGrid({ rules, onCell }: { rules: AvailabilityRule[]; onCell: (weekday: number, hour: number, coverage: Coverage) => void }) {
  const [focus, setFocus] = useState<{ r: number; c: number }>({ r: 0, c: 0 });
  const covered = (weekday: number, hour: number) => hourCoverage(rules, weekday, hour);

  const onKey = (e: KeyboardEvent, r: number, c: number) => {
    let nr = r;
    let nc = c;
    if (e.key === "ArrowDown") nr = Math.min(HOURS.length - 1, r + 1);
    else if (e.key === "ArrowUp") nr = Math.max(0, r - 1);
    else if (e.key === "ArrowRight") nc = Math.min(6, c + 1);
    else if (e.key === "ArrowLeft") nc = Math.max(0, c - 1);
    else if (e.key === "Enter" || e.key === " ") {
      e.preventDefault();
      onCell(DISPLAY_ORDER[c], HOURS[r], covered(DISPLAY_ORDER[c], HOURS[r]));
      return;
    } else return;
    e.preventDefault();
    setFocus({ r: nr, c: nc });
    document.getElementById(`cell-${nr}-${nc}`)?.focus();
  };

  return (
    <div>
      <p id="week-grid-help" className="mb-3 text-sm text-muted">
        Pilih sel kosong untuk menambah ketersediaan di jam tersebut. Gunakan tombol panah untuk berpindah sel dan Enter untuk memilih. Waktu dalam WIB (Asia/Jakarta).
      </p>
      <div
        className="-mx-4 overflow-x-auto px-4 pb-2 sm:mx-0 sm:px-0"
        role="region"
        tabIndex={0}
        aria-label="Kalender mingguan (geser ke samping untuk melihat semua hari)"
      >
      <table role="grid" aria-label="Kalender ketersediaan mingguan" aria-describedby="week-grid-help" className="w-full min-w-[720px] border-collapse text-xs">
        <thead>
          <tr>
            <th scope="col" className="sticky left-0 z-[1] w-16 bg-surface-variant p-2 text-left text-xs font-semibold text-on-surface-variant">
              Jam
            </th>
            {DISPLAY_ORDER.map((d) => (
              <th key={d} scope="col" className="bg-surface-variant p-2 text-xs font-semibold text-on-surface-variant">
                {WEEKDAYS_ID[d]}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {HOURS.map((h, r) => (
            <tr key={h}>
              <th scope="row" className="sticky left-0 z-[1] border-t border-border bg-surface p-2 text-left text-xs font-semibold tabular-nums text-muted">
                {String(h).padStart(2, "0")}:00
              </th>
              {DISPLAY_ORDER.map((d, c) => {
                const on = covered(d, h);
                const cell = CELL_TEXT[on];
                return (
                  <td key={d} className="border-t border-l border-border p-0.5">
                    <button
                      id={`cell-${r}-${c}`}
                      type="button"
                      tabIndex={focus.r === r && focus.c === c ? 0 : -1}
                      aria-label={`${WEEKDAYS_ID[d]} ${String(h).padStart(2, "0")}:00, ${cell.label}`}
                      onKeyDown={(e) => onKey(e, r, c)}
                      onFocus={() => setFocus({ r, c })}
                      onClick={() => onCell(d, h, on)}
                      className={`flex h-11 w-full items-center justify-center rounded-sm text-xs font-semibold transition-colors duration-(--tt-motion-fast) md:pointer-fine:h-9 ${
                        on === "full"
                          ? "bg-secondary-container text-on-secondary-container hover:bg-primary-container hover:text-on-primary-container"
                          : on === "partial"
                            ? "border border-dashed border-on-secondary-container text-on-secondary-container hover:bg-secondary-container"
                            : "hover:bg-surface-variant active:bg-neutral-container"
                      }`}
                    >
                      {cell.text}
                    </button>
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
      </div>
      <p className="mt-2 flex flex-wrap items-center gap-3 text-xs text-muted">
        <span className="inline-flex items-center gap-1.5">
          <span className="inline-block size-3 rounded-xs border border-border bg-secondary-container" aria-hidden="true" />
          Tersedia
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="inline-block size-3 rounded-xs border border-dashed border-on-secondary-container" aria-hidden="true" />
          Sebagian jam tersedia
        </span>
        <span>Jadwal yang sudah dipesan terlihat di halaman Konsultasi.</span>
      </p>
    </div>
  );
}

function Editor({ initial, onSaved }: { initial: AvailabilityRule[]; onSaved: () => void }) {
  const toast = useToast();
  const [rules, setRules] = useState<AvailabilityRule[]>(initial);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [busy, setBusy] = useState(false);
  const [view, setView] = useState<"list" | "grid">("list");
  const dirty = JSON.stringify(rules) !== JSON.stringify(initial);

  const update = (i: number, patch: Partial<AvailabilityRule>) => setRules((rs) => rs.map((r, k) => (k === i ? { ...r, ...patch } : r)));
  const add = (weekday = 1, hour = 9) =>
    setRules((rs) => [...rs, { weekday, start_time: `${String(hour).padStart(2, "0")}:00`, end_time: `${String(Math.min(hour + 1, 23)).padStart(2, "0")}:00` }]);

  const save = async () => {
    const r = safeParseForm(availabilitySchema, { rules });
    if (!r.ok) {
      setErrors(r.errors);
      setView("list");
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

  const sorted = rules.map((r, i) => ({ r, i })).sort((a, b) => DISPLAY_ORDER.indexOf(a.r.weekday) - DISPLAY_ORDER.indexOf(b.r.weekday) || a.r.start_time.localeCompare(b.r.start_time));

  return (
    <div className="space-y-4">
      <Tabs
        id="schedule-view"
        label="Tampilan jadwal"
        value={view}
        onChange={setView}
        tabs={[
          { value: "list", label: "Daftar" },
          { value: "grid", label: "Kalender" },
        ]}
      />
      {errors.rules || errors.form ? <Banner tone="error">{errors.rules ?? errors.form}</Banner> : null}
      <TabPanel tabsId="schedule-view" value={view}>
      {view === "grid" ? (
        <Card>
          <WeekGrid
            rules={rules}
            onCell={(d, h, coverage) => {
              const at = `${WEEKDAYS_ID[d]} ${String(h).padStart(2, "0")}:00`;
              // A (partly) covered hour already belongs to a rule; a new full-hour rule there would only overlap it.
              if (coverage === "full") {
                toast.show(`${at} sudah tersedia. Ubah atau hapus aturannya di tampilan Daftar.`, "info");
                return;
              }
              if (coverage === "partial") {
                toast.show(`${at}: sebagian jam ini sudah termasuk aturan lain. Atur jamnya di tampilan Daftar.`, "info");
                return;
              }
              add(d, h);
              setView("list");
              toast.show(`Aturan ${at} ditambahkan. Sesuaikan lalu simpan.`, "info");
            }}
          />
        </Card>
      ) : (
        <Card title="Aturan ketersediaan" actions={<Button size="sm" variant="secondary" icon="plus" onClick={() => add()}>Tambah Ketersediaan</Button>}>
          {rules.length === 0 ? (
            <p className="text-muted">Belum ada ketersediaan. Orang tua belum bisa memesan konsultasi.</p>
          ) : (
            <ul className="space-y-3">
              {sorted.map(({ r, i }) => (
                <li key={i} className="grid grid-cols-1 items-end gap-3 rounded-md border border-border p-3 sm:grid-cols-[1fr_1fr_1fr_auto]">
                  <SelectField
                    label="Hari"
                    value={String(r.weekday)}
                    options={DISPLAY_ORDER.map((d) => ({ value: String(d), label: WEEKDAYS_ID[d] }))}
                    error={errors[`rules.${i}.weekday`]}
                    onChange={(e) => update(i, { weekday: Number(e.target.value) })}
                  />
                  <TextField label="Mulai" type="time" step={900} value={r.start_time} error={errors[`rules.${i}.start_time`]} onChange={(e) => update(i, { start_time: e.target.value.slice(0, 5) })} />
                  <TextField label="Selesai" type="time" step={900} value={r.end_time} error={errors[`rules.${i}.end_time`]} onChange={(e) => update(i, { end_time: e.target.value.slice(0, 5) })} />
                  <Button variant="ghost" icon="trash" onClick={() => setRules((rs) => rs.filter((_, k) => k !== i))}>
                    Hapus<SrOnly>aturan {WEEKDAYS_ID[r.weekday]} {r.start_time}</SrOnly>
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </Card>
      )}
      </TabPanel>
      <div className="sticky bottom-0 z-10 -mx-4 flex flex-wrap items-center justify-end gap-2 border-t border-border bg-surface/95 px-4 py-3 shadow-2 backdrop-blur sm:mx-0 sm:rounded-lg sm:border-0 sm:px-3">
        {dirty ? (
          <span className="mr-auto text-sm text-warning" role="status">
            Ada perubahan yang belum disimpan.
          </span>
        ) : null}
        <Button variant="secondary" disabledReason={dirty ? undefined : "Tidak ada perubahan."} onClick={() => setRules(initial)}>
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
  const state = useApi(async (s) => normalizeRules(await teacherApi.availability(s)), []);
  return (
    <>
      <PageHeader title="Jadwal" description="Atur jam ketersediaan mingguan untuk konsultasi (WIB). Menyimpan akan mengganti semua aturan sebelumnya." />
      <AsyncView state={state}>{(rules) => <Editor key={JSON.stringify(rules)} initial={rules} onSaved={state.reload} />}</AsyncView>
    </>
  );
}
