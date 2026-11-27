"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import type { LearningCategoryCode, LearningContent } from "@/lib/api/types";
import { LEARNING_CATEGORY_LABELS } from "@/lib/status";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { Checkbox, TextField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { ActiveBadge, emptyToNull } from "@/components/admin/common";
import { FormDialog, parseIntField } from "@/components/admin/form-dialog";
import { SrOnly } from "@/components/ui/sr-only";

const CATEGORIES: LearningCategoryCode[] = ["NUMBER", "LETTER", "VOCABULARY", "OBJECT"];

const TEXT_FIELDS = [
  ["emoji", "Emoji"],
  ["word_id", "Kata (Indonesia)"],
  ["word_en", "Kata (Inggris)"],
  ["sentence_id", "Kalimat (Indonesia)"],
  ["sentence_en", "Kalimat (Inggris)"],
  ["audio_text_id", "Teks audio (Indonesia)"],
  ["audio_text_en", "Teks audio (Inggris)"],
] as const;

type TextKey = (typeof TEXT_FIELDS)[number][0];

type Draft = Record<TextKey | "key" | "display" | "quantity" | "sort_order", string> & { is_active: boolean };

const EMPTY: Draft = {
  key: "",
  display: "",
  quantity: "",
  emoji: "",
  word_id: "",
  word_en: "",
  sentence_id: "",
  sentence_en: "",
  audio_text_id: "",
  audio_text_en: "",
  sort_order: "0",
  is_active: true,
};

function toDraft(c: LearningContent): Draft {
  return {
    key: c.key,
    display: c.display,
    quantity: c.quantity === null || c.quantity === undefined ? "" : String(c.quantity),
    emoji: c.emoji ?? "",
    word_id: c.word_id ?? "",
    word_en: c.word_en ?? "",
    sentence_id: c.sentence_id ?? "",
    sentence_en: c.sentence_en ?? "",
    audio_text_id: c.audio_text_id ?? "",
    audio_text_en: c.audio_text_en ?? "",
    sort_order: String(c.sort_order ?? 0),
    is_active: c.is_active,
  };
}

export default function AdminContentPage() {
  const toast = useToast();
  const confirm = useConfirm();
  const [category, setCategory] = useState<LearningCategoryCode>("NUMBER");
  const state = useApi((s) => adminApi.contents({ category }, s), [category]);
  const [editing, setEditing] = useState<LearningContent | "new" | null>(null);
  const [draft, setDraft] = useState<Draft>(EMPTY);
  const [errors, setErrors] = useState<Record<string, string>>({});

  const openForm = (c: LearningContent | "new") => {
    setEditing(c);
    setErrors({});
    setDraft(c === "new" ? EMPTY : toDraft(c));
  };

  const set = <K extends keyof Draft>(k: K, v: Draft[K]) => {
    setDraft((d) => ({ ...d, [k]: v }));
    setErrors((e) => ({ ...e, [k]: "" }));
  };

  const submit = async () => {
    const e: Record<string, string> = {};
    if (!draft.key.trim()) e.key = "Kunci wajib diisi.";
    if (!draft.display.trim()) e.display = "Tampilan wajib diisi.";
    const quantity = parseIntField(draft.quantity);
    if (quantity === undefined || (quantity !== null && quantity < 0)) e.quantity = "Jumlah harus bilangan bulat ≥ 0.";
    const sort = parseIntField(draft.sort_order);
    if (sort === undefined) e.sort_order = "Urutan harus berupa bilangan bulat.";
    setErrors(e);
    if (Object.values(e).some(Boolean)) return false;
    const body = {
      key: draft.key.trim(),
      display: draft.display.trim(),
      quantity: quantity ?? null,
      emoji: emptyToNull(draft.emoji),
      word_id: emptyToNull(draft.word_id),
      word_en: emptyToNull(draft.word_en),
      sentence_id: emptyToNull(draft.sentence_id),
      sentence_en: emptyToNull(draft.sentence_en),
      audio_text_id: emptyToNull(draft.audio_text_id),
      audio_text_en: emptyToNull(draft.audio_text_en),
      sort_order: sort ?? 0,
      is_active: draft.is_active,
    };
    if (editing === "new") {
      await adminApi.createContent({ ...body, category_code: category, image_url: null });
      toast.success("Konten dibuat.");
    } else if (editing) {
      await adminApi.updateContent(editing.id, body);
      toast.success("Konten diperbarui.");
    }
    state.reload();
    return true;
  };

  const label = LEARNING_CATEGORY_LABELS[category] ?? category;

  return (
    <>
      <PageHeader
        title="Konten Belajar"
        description="Konten belajar gratis di aplikasi orang tua: angka, huruf, kosakata, dan benda. Orang tua memandu anak saat memakainya."
        actions={
          <Button icon="plus" onClick={() => openForm("new")}>
            Tambah Konten
          </Button>
        }
      />
      <Tabs id="content-category" label="Kategori konten" value={category} onChange={setCategory} tabs={CATEGORIES.map((c) => ({ value: c, label: LEARNING_CATEGORY_LABELS[c] ?? c }))} />
      <TabPanel tabsId="content-category" value={category}>
      <AsyncView
        state={state}
        isEmpty={(d) => d.length === 0}
        empty={<EmptyState icon="sparkle" title={`Belum ada konten ${label.toLowerCase()}`} description="Tambahkan konten pertama untuk kategori ini." />}
      >
        {(rows) => (
          <DataTable<LearningContent>
            caption={`Konten ${label}`}
            rows={[...rows].sort((a, b) => a.sort_order - b.sort_order)}
            rowKey={(c) => c.id}
            columns={[
              {
                key: "d",
                header: "Tampilan",
                cell: (c) => (
                  <span className="font-semibold">
                    {c.emoji ? <span aria-hidden="true">{c.emoji} </span> : null}
                    {c.display}
                  </span>
                ),
              },
              { key: "k", header: "Kunci", cell: (c) => <code className="text-xs">{c.key}</code> },
              { key: "w", header: "Kata (ID / EN)", cell: (c) => `${c.word_id ?? "–"} / ${c.word_en ?? "–"}`, hideOnMobile: true },
              { key: "q", header: "Jumlah", align: "right", cell: (c) => c.quantity ?? "–", hideOnMobile: true },
              { key: "o", header: "Urutan", align: "right", cell: (c) => c.sort_order },
              { key: "s", header: "Status", cell: (c) => <ActiveBadge active={c.is_active} /> },
              {
                key: "a",
                header: "Aksi",
                cell: (c) => (
                  <div className="flex flex-wrap gap-1">
                    <Button size="sm" variant="ghost" icon="edit" onClick={() => openForm(c)}>
                      Ubah<SrOnly>{c.display}</SrOnly>
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      icon="trash"
                      onClick={() =>
                        confirm.open({
                          title: `Hapus konten "${c.display}"?`,
                          description: "Konten akan hilang dari aplikasi orang tua dan tidak dapat dikembalikan. Label simulasi yang terhubung mungkin perlu diperbarui.",
                          confirmLabel: "Hapus",
                          destructive: true,
                          onConfirm: async () => {
                            await adminApi.deleteContent(c.id);
                            toast.success("Konten dihapus.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Hapus<SrOnly>{c.display}</SrOnly>
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        )}
      </AsyncView>
      </TabPanel>
      <FormDialog open={editing !== null} onClose={() => setEditing(null)} title={editing === "new" ? `Tambah konten ${label.toLowerCase()}` : "Ubah konten"} onSubmit={submit} onFieldErrors={setErrors}>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField label="Kunci" required value={draft.key} error={errors.key} hint="Unik per kategori, mis. number_3." maxLength={100} onChange={(e) => set("key", e.target.value)} />
          <TextField label="Tampilan" required value={draft.display} error={errors.display} hint="Mis. 3, A, Apel." maxLength={100} onChange={(e) => set("display", e.target.value)} />
          <TextField label="Jumlah" type="number" inputMode="numeric" value={draft.quantity} error={errors.quantity} hint="Opsional, untuk konten angka." onChange={(e) => set("quantity", e.target.value)} />
          {TEXT_FIELDS.map(([k, l]) => (
            <TextField key={k} label={l} value={draft[k]} error={errors[k]} maxLength={k.startsWith("sentence") || k.startsWith("audio") ? 500 : 100} onChange={(e) => set(k, e.target.value)} />
          ))}
          <TextField label="Urutan" type="number" inputMode="numeric" value={draft.sort_order} error={errors.sort_order} onChange={(e) => set("sort_order", e.target.value)} />
        </div>
        <Checkbox label="Aktif" checked={draft.is_active} onChange={(v) => set("is_active", v)} />
      </FormDialog>
      {confirm.element}
    </>
  );
}
