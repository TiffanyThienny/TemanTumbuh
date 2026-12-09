"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { teacherApi, type MaterialBody } from "@/lib/api/teacher";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { Material } from "@/lib/api/types";
import { MATERIAL_TYPES, materialFormSchema, type MaterialFormInput } from "@/lib/validation/material";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { MATERIAL_TYPE_LABELS } from "@/lib/status";
import { formatIDR } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Checkbox, FormErrorSummary, SelectField, TextArea, TextField, focusFirstInvalid } from "@/components/ui/field";
import { SearchableSelect } from "@/components/ui/searchable-select";
import { Banner } from "@/components/ui/states";
import { Icon } from "@/components/ui/icon";

export function toFormInput(m?: Material): MaterialFormInput {
  return {
    title: m?.title ?? "",
    description: m?.description ?? "",
    category_id: m?.category?.id ?? "",
    language: m?.language ?? "id",
    material_type: m?.material_type ?? "PDF",
    price: m ? String(m.price) : "0",
    subscription_eligible: m?.subscription_eligible ?? false,
  };
}

/** Visible labels for the error summary (same text as the field labels). */
const FIELD_LABELS: Record<string, string> = {
  title: "Judul",
  description: "Deskripsi",
  category_id: "Kategori",
  language: "Bahasa",
  material_type: "Jenis materi",
  price: "Harga",
  subscription_eligible: "Termasuk langganan",
};

/** One numbered form section (heading + grouped fields). */
export function FormSection({
  step,
  title,
  description,
  disabled,
  children,
  as = "fieldset",
}: {
  step: number;
  title: string;
  description?: ReactNode;
  disabled?: boolean;
  children: ReactNode;
  /** "div" for sections whose controls act on their own (uploads), not on the form submit. */
  as?: "fieldset" | "div";
}) {
  const id = useId();
  const body = <div className="flex flex-col gap-4">{children}</div>;
  return (
    <section aria-labelledby={`${id}-t`} className="rounded-xl border border-border bg-surface p-5 shadow-1 sm:p-6">
      <div className="mb-5 flex items-start gap-3">
        <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-secondary-container text-sm font-bold text-on-secondary-container" aria-hidden="true">
          {step}
        </span>
        <div className="min-w-0">
          <h2 id={`${id}-t`} className="font-friendly text-base leading-6 font-bold text-on-surface">
            {title}
          </h2>
          {description ? <div className="text-sm text-muted">{description}</div> : null}
        </div>
      </div>
      {as === "fieldset" ? (
        <fieldset disabled={disabled} aria-labelledby={`${id}-t`} className="min-w-0">
          {body}
        </fieldset>
      ) : (
        body
      )}
    </section>
  );
}

/** Right-hand checklist for the create page: what is filled in, and the save button. */
function FormSummary({ items, children }: { items: { label: string; done: boolean; optional?: boolean }[]; children: ReactNode }) {
  const required = items.filter((i) => !i.optional);
  const done = required.filter((i) => i.done).length;
  return (
    <aside className="hidden lg:block" aria-label="Kelengkapan materi">
      <div className="sticky top-[calc(var(--tt-height-header)+16px)] space-y-4">
        <div className="rounded-xl border border-border bg-surface p-5 shadow-1">
          <p className="font-friendly text-base font-bold">Kelengkapan</p>
          <p className="mt-0.5 text-sm text-muted">
            {done} dari {required.length} wajib terisi
          </p>
          <div className="mt-3 h-2 overflow-hidden rounded-full bg-surface-variant" aria-hidden="true">
            <span className="block h-full rounded-full bg-primary transition-[width] duration-(--tt-motion-base)" style={{ width: `${(done / Math.max(1, required.length)) * 100}%` }} />
          </div>
          <ul className="mt-4 space-y-2.5 text-sm">
            {items.map((i) => (
              <li key={i.label} className="flex items-center gap-2.5">
                <span
                  className={`flex size-5 shrink-0 items-center justify-center rounded-full ${i.done ? "bg-primary text-on-primary" : "border-2 border-border-strong"}`}
                  aria-hidden="true"
                >
                  {i.done ? <Icon name="checkSmall" size={14} /> : null}
                </span>
                <span className={i.done ? "text-on-surface" : "text-on-surface-variant"}>
                  {i.label}
                  {i.optional ? <span className="text-muted"> (opsional)</span> : null}
                  <span className="sr-only">{i.done ? ": sudah" : ": belum"}</span>
                </span>
              </li>
            ))}
          </ul>
          <div className="mt-5 border-t border-border pt-4">{children}</div>
        </div>
        <div className="rounded-xl bg-secondary-container p-5 text-on-secondary-container">
          <p className="flex items-center gap-2 text-sm font-bold">
            <Icon name="leaf" size={16} />
            Tips materi yang disukai orang tua
          </p>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-sm">
            <li>Judul singkat yang menyebut topik dan usia anak.</li>
            <li>Deskripsi berisi langkah bermain bersama anak.</li>
            <li>Sampul cerah agar mudah dikenali.</li>
          </ul>
        </div>
      </div>
    </aside>
  );
}

/**
 * Material create/edit form (TT-020): sections Informasi dasar, Konten dan berkas (slot, edit page
 * only), Harga dan akses, Kategori dan usia. Fields, validation and the request body are unchanged.
 * The action bar sticks to the bottom of the screen on small viewports.
 */
export function MaterialForm({
  initial,
  readOnlyReason,
  onSubmit,
  submitLabel,
  onDirtyChange,
  filesSection,
  submitVariant = "primary",
  mainFileReady,
}: {
  initial?: Material;
  readOnlyReason?: string;
  onSubmit: (body: MaterialBody) => Promise<void>;
  submitLabel: string;
  onDirtyChange?: (dirty: boolean) => void;
  /** Uploads (edit page). Without it the section explains that files come after the first save. */
  filesSection?: ReactNode;
  /** "secondary" when the page already has a primary action (e.g. "Ajukan Review"). */
  submitVariant?: "primary" | "secondary";
  /** When set (create page), a checklist column with the save button is shown on large screens. */
  mainFileReady?: boolean;
}) {
  const categories = useApi((s) => teacherApi.categories(s), []);
  const [v, setV] = useState<MaterialFormInput>(() => toFormInput(initial));
  const [errors, setErrors] = useState<FieldErrors>({});
  const [serverError, setServerError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [dirty, setDirty] = useState(false);
  const form = useRef<HTMLFormElement>(null);

  useEffect(() => {
    onDirtyChange?.(dirty);
  }, [dirty, onDirtyChange]);

  // Unsaved-changes guard for reloads / tab close.
  useEffect(() => {
    if (!dirty) return;
    const h = (e: BeforeUnloadEvent) => {
      e.preventDefault();
    };
    window.addEventListener("beforeunload", h);
    return () => window.removeEventListener("beforeunload", h);
  }, [dirty]);

  const set = <K extends keyof MaterialFormInput>(k: K, val: MaterialFormInput[K]) => {
    setV((s) => ({ ...s, [k]: val }));
    setDirty(true);
  };

  const blur = (k: string) => {
    const r = safeParseForm(materialFormSchema, v);
    setErrors((e) => {
      const n = { ...e };
      if (!r.ok && r.errors[k]) n[k] = r.errors[k];
      else delete n[k];
      return n;
    });
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setServerError(null);
    const r = safeParseForm(materialFormSchema, v);
    if (!r.ok) {
      setErrors(r.errors);
      focusFirstInvalid(form.current);
      return;
    }
    setErrors({});
    setBusy(true);
    try {
      await onSubmit(r.data);
      setDirty(false);
    } catch (err) {
      const fe = serverFieldErrors(err);
      if (fe) setErrors(fe);
      setServerError(errorMessage(err));
      focusFirstInvalid(form.current);
    } finally {
      setBusy(false);
    }
  };

  const readOnly = Boolean(readOnlyReason);
  const priceNum = Number(v.price);
  const withSummary = mainFileReady !== undefined;
  const submitButton = (
    <Button type="submit" variant={submitVariant} loading={busy} disabledReason={readOnlyReason} className={withSummary ? "w-full" : undefined}>
      {submitLabel}
    </Button>
  );
  const categoryOptions = (categories.data ?? []).filter((c) => c.is_active).map((c) => ({ value: c.id, label: c.name }));

  return (
    <form ref={form} noValidate onSubmit={submit} className={withSummary ? "grid grid-cols-1 items-start gap-5 lg:grid-cols-[minmax(0,1fr)_300px]" : ""}>
      <div className="flex min-w-0 flex-col gap-4">
      {readOnlyReason ? <Banner tone="info">{readOnlyReason}</Banner> : null}
      <FormErrorSummary errors={errors} labels={FIELD_LABELS} />
      {serverError ? <Banner tone="error">{serverError}</Banner> : null}

      <FormSection step={1} title="Informasi dasar" description="Judul dan deskripsi yang dilihat orang tua di marketplace." disabled={readOnly}>
        <TextField label="Judul" name="title" required maxLength={150} value={v.title} error={errors.title} hint="3–150 karakter." onChange={(e) => set("title", e.target.value)} onBlur={() => blur("title")} />
        <TextArea
          label="Deskripsi"
          name="description"
          maxLength={5000}
          rows={6}
          value={v.description}
          error={errors.description}
          hint="Jelaskan isi materi dan cara orang tua memakainya bersama anak."
          onChange={(e) => set("description", e.target.value)}
          onBlur={() => blur("description")}
        />
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <SelectField
            label="Jenis materi"
            name="material_type"
            required
            value={v.material_type}
            error={errors.material_type}
            options={MATERIAL_TYPES.map((t) => ({ value: t, label: MATERIAL_TYPE_LABELS[t] }))}
            onChange={(e) => set("material_type", e.target.value as MaterialFormInput["material_type"])}
          />
          <SelectField
            label="Bahasa"
            name="language"
            required
            value={v.language}
            error={errors.language}
            options={[
              { value: "id", label: "Bahasa Indonesia" },
              { value: "en", label: "English" },
            ]}
            onChange={(e) => set("language", e.target.value as "id" | "en")}
          />
        </div>
      </FormSection>

      <FormSection step={2} title="Konten dan berkas" as="div" description="File utama wajib ada sebelum materi diajukan untuk review.">
        {filesSection ?? <p className="text-sm text-muted">Simpan draf terlebih dahulu. Setelah itu kamu dapat mengunggah file utama, pratinjau, dan sampul.</p>}
      </FormSection>

      <FormSection step={3} title="Harga dan akses" description="Harga akhir dan komisi dihitung oleh server." disabled={readOnly}>
        <TextField
          label="Harga (Rp)"
          name="price"
          required
          inputMode="numeric"
          value={String(v.price)}
          error={errors.price}
          className="sm:max-w-xs"
          hint={Number.isFinite(priceNum) ? `${formatIDR(priceNum)} · harga 0 berarti tidak dijual satuan (hanya lewat langganan bila “Termasuk langganan” dicentang), maksimal Rp 10.000.000.` : "Isi angka tanpa titik."}
          onChange={(e) => set("price", e.target.value.replace(/[^\d]/g, ""))}
          onBlur={() => blur("price")}
        />
        <Checkbox
          label="Termasuk langganan"
          name="subscription_eligible"
          description="Orang tua dengan langganan aktif dapat membuka materi ini tanpa membeli."
          checked={v.subscription_eligible}
          onChange={(c) => set("subscription_eligible", c)}
        />
      </FormSection>

      <FormSection step={4} title="Kategori dan usia" description="Materi TemanTumbuh ditujukan untuk anak usia 3–6 tahun yang belajar bersama orang tua." disabled={readOnly}>
        <SearchableSelect
          label="Kategori"
          name="category_id"
          required
          value={v.category_id}
          options={categoryOptions}
          disabled={readOnly || categories.loading}
          error={errors.category_id ?? (categories.error ? `Gagal memuat kategori. ${errorMessage(categories.error)}` : undefined)}
          placeholder={categories.loading ? "Memuat kategori…" : "Pilih kategori"}
          emptyText="Kategori tidak ditemukan."
          className="sm:max-w-md"
          onChange={(val) => set("category_id", val)}
          onBlur={() => blur("category_id")}
        />
        {categories.error ? (
          <div>
            <Button size="sm" variant="secondary" icon="refresh" onClick={categories.reload}>
              Muat ulang kategori
            </Button>
          </div>
        ) : null}
      </FormSection>

      <div
        className={`sticky bottom-0 z-10 -mx-4 flex flex-wrap items-center justify-end gap-2 border-t border-border bg-surface/95 px-4 py-3 shadow-2 backdrop-blur sm:-mx-6 sm:px-6 md:static md:mx-0 md:rounded-xl md:border md:px-4 md:shadow-1 ${withSummary ? "lg:hidden" : ""}`}
      >
        {dirty ? (
          <span className="mr-auto flex items-center gap-1 text-sm text-warning" role="status">
            Ada perubahan yang belum disimpan.
          </span>
        ) : null}
        {submitButton}
      </div>
      </div>
      {withSummary ? (
        <FormSummary
          items={[
            { label: "Judul", done: v.title.trim().length >= 3 },
            { label: "Jenis dan bahasa", done: Boolean(v.material_type && v.language) },
            { label: "File utama", done: Boolean(mainFileReady) },
            { label: "Harga", done: v.price !== "" && Number.isFinite(priceNum) },
            { label: "Kategori", done: Boolean(v.category_id) },
            { label: "Deskripsi", done: v.description.trim().length > 0, optional: true },
          ]}
        >
          {submitButton}
          <p className="mt-2 text-center text-xs text-muted">{dirty ? "Ada perubahan yang belum disimpan." : "Harga akhir dan komisi dihitung oleh server."}</p>
        </FormSummary>
      ) : null}
    </form>
  );
}
