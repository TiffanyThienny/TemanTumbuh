"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import type { Plan, PlanAccess, Subscription } from "@/lib/api/types";
import { formatDate, formatIDR } from "@/lib/format";
import { statusOptions } from "@/lib/status";
import { AsyncView, Banner, EmptyState } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { FilterToolbar, optionLabel } from "@/components/ui/filter-toolbar";
import { Button } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { Checkbox, SelectField, TextArea, TextField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { Pagination } from "@/components/ui/pagination";
import { useToast } from "@/components/ui/toast";
import { ActiveBadge, Section } from "@/components/admin/common";
import { FormDialog, parseIntField } from "@/components/admin/form-dialog";
import { SrOnly } from "@/components/ui/sr-only";

interface Draft {
  name: string;
  description: string;
  price: string;
  duration_days: string;
  benefits: string;
  is_active: boolean;
  access: PlanAccess;
}

const EMPTY: Draft = { name: "", description: "", price: "", duration_days: "30", benefits: "", is_active: true, access: "MATERIALS" };

/** ADR 0024: what each plan opens. */
const PLAN_ACCESS_LABEL: Record<PlanAccess, string> = {
  MATERIALS: "Materi langganan",
  AI: "Fitur AI (Main Ajaib)",
  ALL: "Materi + fitur AI",
};
const ACCESS_OPTIONS = (Object.keys(PLAN_ACCESS_LABEL) as PlanAccess[]).map((v) => ({ value: v, label: PLAN_ACCESS_LABEL[v] }));

const SUB_STATUS_OPTIONS = statusOptions("subscription");

type AdminSubscription = Subscription & { parent?: { id: string; name: string } };

function PlansSection() {
  const toast = useToast();
  const state = useApi((s) => adminApi.plans(s), []);
  const [editing, setEditing] = useState<Plan | "new" | null>(null);
  const [draft, setDraft] = useState<Draft>(EMPTY);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [priceConfirm, setPriceConfirm] = useState(false);

  const openForm = (p: Plan | "new") => {
    setEditing(p);
    setErrors({});
    setPriceConfirm(false);
    setDraft(
      p === "new"
        ? EMPTY
        : { name: p.name, description: p.description ?? "", price: String(p.price), duration_days: String(p.duration_days), benefits: (p.benefits ?? []).join("\n"), is_active: p.is_active, access: p.access ?? "MATERIALS" },
    );
  };

  const set = <K extends keyof Draft>(k: K, v: Draft[K]) => {
    setDraft((d) => ({ ...d, [k]: v }));
    setErrors((e) => ({ ...e, [k]: "" }));
    if (k === "price") setPriceConfirm(false);
  };

  const submit = async () => {
    const e: Record<string, string> = {};
    if (draft.name.trim().length < 2) e.name = "Nama paket wajib diisi, minimal 2 karakter.";
    const price = parseIntField(draft.price);
    if (price === undefined || price === null || price < 0) e.price = "Harga wajib diisi dalam Rupiah (bilangan bulat ≥ 0).";
    const days = parseIntField(draft.duration_days);
    if (days === undefined || days === null || days < 1) e.duration_days = "Durasi minimal 1 hari.";
    setErrors(e);
    if (Object.values(e).some(Boolean)) return false;
    const body = {
      name: draft.name.trim(),
      description: draft.description.trim(),
      price: price as number,
      duration_days: days as number,
      benefits: draft.benefits
        .split("\n")
        .map((s) => s.trim())
        .filter(Boolean),
      is_active: draft.is_active,
      access: draft.access,
    };
    if (editing === "new") {
      await adminApi.createPlan(body);
      toast.success("Paket langganan dibuat.");
    } else if (editing) {
      if (body.price !== editing.price && !priceConfirm) {
        // Two-step confirmation inside the dialog for price changes.
        setPriceConfirm(true);
        return false;
      }
      await adminApi.updatePlan(editing.id, body);
      toast.success("Paket langganan diperbarui.");
    }
    state.reload();
    return true;
  };

  const priceChanged = editing && editing !== "new" && parseIntField(draft.price) !== editing.price;

  return (
    <Section
      title="Paket langganan"
      actions={
        <Button icon="plus" onClick={() => openForm("new")}>
          Tambah Paket
        </Button>
      }
    >
      <AsyncView state={state} isEmpty={(d) => d.data.length === 0} empty={<EmptyState icon="card" title="Belum ada paket" description="Buat paket langganan pertama." />}>
        {(d) => (
          <DataTable<Plan>
            caption="Paket langganan"
            rows={d.data}
            rowKey={(p) => p.id}
            columns={[
              {
                key: "n",
                header: "Nama",
                cell: (p) => (
                  <div>
                    <p className="font-semibold">{p.name}</p>
                    {p.benefits?.length ? <p className="text-xs text-muted">{p.benefits.length} manfaat</p> : null}
                  </div>
                ),
              },
              { key: "x", header: "Membuka", cell: (p) => PLAN_ACCESS_LABEL[p.access ?? "MATERIALS"] },
              { key: "p", header: "Harga", align: "right", cell: (p) => formatIDR(p.price) },
              { key: "d", header: "Durasi", align: "right", cell: (p) => `${p.duration_days} hari` },
              { key: "s", header: "Status", cell: (p) => <ActiveBadge active={p.is_active} /> },
              {
                key: "a",
                header: "Aksi",
                cell: (p) => (
                  <Button size="sm" variant="ghost" icon="edit" onClick={() => openForm(p)}>
                    Ubah<SrOnly>{p.name}</SrOnly>
                  </Button>
                ),
              },
            ]}
          />
        )}
      </AsyncView>
      <FormDialog
        open={editing !== null}
        onClose={() => setEditing(null)}
        title={editing === "new" ? "Tambah paket langganan" : "Ubah paket langganan"}
        submitLabel={priceConfirm ? "Ya, ubah harga" : "Simpan"}
        onSubmit={submit}
        onFieldErrors={setErrors}
      >
        <TextField label="Nama paket" required value={draft.name} error={errors.name} maxLength={100} onChange={(e) => set("name", e.target.value)} />
        <TextArea label="Deskripsi" value={draft.description} error={errors.description} maxLength={1000} onChange={(e) => set("description", e.target.value)} />
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <TextField label="Harga (Rp)" required type="number" inputMode="numeric" min={0} value={draft.price} error={errors.price} onChange={(e) => set("price", e.target.value)} />
          <TextField label="Durasi (hari)" required type="number" inputMode="numeric" min={1} value={draft.duration_days} error={errors.duration_days} onChange={(e) => set("duration_days", e.target.value)} />
        </div>
        <SelectField
          label="Membuka"
          hint="Materi: materi berlabel langganan. Fitur AI: Tebak Benda, Benda Kesayanganku, Gerak & Joget, Menggambar Ajaib."
          required
          options={ACCESS_OPTIONS}
          value={draft.access}
          error={errors.access}
          onChange={(e) => set("access", e.target.value as PlanAccess)}
        />
        <TextArea label="Manfaat" hint="Satu manfaat per baris." value={draft.benefits} error={errors.benefits} onChange={(e) => set("benefits", e.target.value)} />
        <Checkbox label="Aktif (dapat dibeli)" checked={draft.is_active} onChange={(v) => set("is_active", v)} />
        {priceChanged ? (
          <Banner tone="warning">
            {priceConfirm ? "Konfirmasi: " : ""}Perubahan harga hanya berlaku untuk pesanan baru. Pesanan dan langganan yang sudah ada tidak berubah.
          </Banner>
        ) : null}
      </FormDialog>
    </Section>
  );
}

function SubscriptionsSection() {
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const state = useApi((s) => adminApi.subscriptions({ status, page, page_size: pageSize }, s), [status, page, pageSize]);
  return (
    <Section title="Langganan pengguna">
      <FilterToolbar
        label="Filter langganan"
        active={status ? [{ key: "status", label: optionLabel("Status", SUB_STATUS_OPTIONS, status), onClear: () => { setStatus(""); setPage(1); } }] : []}
        onReset={() => {
          setStatus("");
          setPage(1);
        }}
      >
        <SelectField
          label="Status"
          value={status}
          placeholder="Semua status"
          options={SUB_STATUS_OPTIONS}
          className="w-full sm:w-56"
          onChange={(e) => {
            setStatus(e.target.value);
            setPage(1);
          }}
        />
      </FilterToolbar>
      <AsyncView
        state={state}
        isEmpty={(d) => d.data.length === 0}
        empty={
          <EmptyState
            icon="card"
            title={status ? "Langganan tidak ditemukan" : "Belum ada langganan"}
            description={status ? "Tidak ada langganan dengan status ini." : "Langganan orang tua akan muncul di sini setelah pembayaran terverifikasi."}
            action={status ? <Button variant="secondary" onClick={() => { setStatus(""); setPage(1); }}>Reset filter</Button> : undefined}
          />
        }
      >
        {(d) => (
          <>
            <DataTable<AdminSubscription>
              caption="Daftar langganan"
              rows={d.data}
              rowKey={(s) => s.id}
              columns={[
                { key: "u", header: "Orang tua", cell: (s) => s.parent?.name ?? "–" },
                { key: "p", header: "Paket", cell: (s) => s.plan?.name ?? "–" },
                { key: "s", header: "Status", cell: (s) => <StatusBadge domain="subscription" value={s.status} /> },
                { key: "a", header: "Mulai", cell: (s) => formatDate(s.starts_at), hideOnMobile: true },
                { key: "e", header: "Berakhir", cell: (s) => formatDate(s.ends_at) },
              ]}
            />
            <Pagination
              meta={d.meta}
              onPage={setPage}
              onPageSize={(n) => {
                setPageSize(n);
                setPage(1);
              }}
            />
          </>
        )}
      </AsyncView>
    </Section>
  );
}

export default function AdminSubscriptionsPage() {
  return (
    <>
      <PageHeader title="Langganan" description="Kelola paket langganan dan pantau langganan orang tua. Perubahan harga hanya berlaku untuk pesanan baru." />
      <div className="space-y-6">
        <PlansSection />
        <SubscriptionsSection />
      </div>
    </>
  );
}
