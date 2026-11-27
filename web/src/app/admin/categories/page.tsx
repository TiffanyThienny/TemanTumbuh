"use client";

import { useState } from "react";
import { adminApi } from "@/lib/api/admin";
import { useApi } from "@/lib/hooks/use-api";
import type { Category, CategoryType } from "@/lib/api/types";
import { AsyncView, EmptyState } from "@/components/ui/states";
import { PageHeader, TabPanel, Tabs } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { Checkbox, TextField } from "@/components/ui/field";
import { DataTable } from "@/components/ui/table";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/api/errors";
import { ActiveBadge } from "@/components/admin/common";
import { FormDialog, parseIntField } from "@/components/admin/form-dialog";
import { SrOnly } from "@/components/ui/sr-only";

interface Draft {
  code: string;
  name: string;
  slug: string;
  sort_order: string;
  is_active: boolean;
}

const EMPTY: Draft = { code: "", name: "", slug: "", sort_order: "0", is_active: true };

function slugify(s: string) {
  return s
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

export default function AdminCategoriesPage() {
  const toast = useToast();
  const confirm = useConfirm();
  const [type, setType] = useState<CategoryType>("MARKETPLACE");
  const state = useApi((s) => adminApi.categories({ type }, s), [type]);
  const [editing, setEditing] = useState<Category | "new" | null>(null);
  const [draft, setDraft] = useState<Draft>(EMPTY);
  const [errors, setErrors] = useState<Record<string, string>>({});

  const openForm = (c: Category | "new") => {
    setEditing(c);
    setErrors({});
    setDraft(c === "new" ? EMPTY : { code: c.code ?? "", name: c.name, slug: c.slug, sort_order: String(c.sort_order), is_active: c.is_active });
  };

  const set = <K extends keyof Draft>(k: K, v: Draft[K]) => {
    setDraft((d) => ({ ...d, [k]: v }));
    setErrors((e) => ({ ...e, [k]: "" }));
  };

  const submit = async () => {
    const e: Record<string, string> = {};
    const isNew = editing === "new";
    if (draft.name.trim().length < 2) e.name = "Nama wajib diisi, minimal 2 karakter.";
    if (!/^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(draft.slug.trim())) e.slug = "Slug hanya huruf kecil, angka, dan tanda hubung.";
    const sort = parseIntField(draft.sort_order);
    if (sort === undefined) e.sort_order = "Urutan harus berupa bilangan bulat.";
    if (isNew && type === "LEARNING" && !/^[A-Z][A-Z0-9_]*$/.test(draft.code.trim())) e.code = "Kode wajib, huruf kapital (mis. NUMBER).";
    setErrors(e);
    if (Object.values(e).some(Boolean)) return false;
    const base = { name: draft.name.trim(), slug: draft.slug.trim(), sort_order: sort ?? 0, is_active: draft.is_active };
    if (isNew) {
      await adminApi.createCategory({ ...base, type, code: type === "LEARNING" ? draft.code.trim() : null });
      toast.success("Kategori dibuat.");
    } else if (editing) {
      await adminApi.updateCategory(editing.id, base);
      toast.success("Kategori diperbarui.");
    }
    state.reload();
    return true;
  };

  return (
    <>
      <PageHeader
        title="Kategori"
        description="Kategori marketplace untuk materi guru, dan kategori belajar untuk aktivitas yang dipandu orang tua di aplikasi. Kategori yang masih dipakai tidak dapat dihapus; nonaktifkan saja."
        actions={
          <Button icon="plus" onClick={() => openForm("new")}>
            Tambah Kategori
          </Button>
        }
      />
      <Tabs
        id="category-type"
        label="Jenis kategori"
        value={type}
        onChange={setType}
        tabs={[
          { value: "MARKETPLACE", label: "Marketplace" },
          { value: "LEARNING", label: "Belajar" },
        ]}
      />
      <TabPanel tabsId="category-type" value={type}>
      <AsyncView
        state={state}
        isEmpty={(d) => d.length === 0}
        empty={<EmptyState icon="tag" title="Belum ada kategori" description="Tambahkan kategori pertama untuk jenis ini." />}
      >
        {(rows) => (
          <DataTable<Category>
            caption={`Kategori ${type === "MARKETPLACE" ? "marketplace" : "belajar"}`}
            rows={[...rows].sort((a, b) => a.sort_order - b.sort_order)}
            rowKey={(c) => c.id}
            columns={[
              { key: "n", header: "Nama", cell: (c) => <span className="font-semibold">{c.name}</span> },
              ...(type === "LEARNING" ? [{ key: "code", header: "Kode", cell: (c: Category) => <code>{c.code ?? "–"}</code> }] : []),
              { key: "slug", header: "Slug", cell: (c) => <code className="text-xs">{c.slug}</code>, hideOnMobile: true },
              { key: "o", header: "Urutan", align: "right", cell: (c) => c.sort_order },
              { key: "s", header: "Status", cell: (c) => <ActiveBadge active={c.is_active} /> },
              {
                key: "a",
                header: "Aksi",
                cell: (c) => (
                  <div className="flex flex-wrap gap-1">
                    <Button size="sm" variant="ghost" icon="edit" onClick={() => openForm(c)}>
                      Ubah<SrOnly>{c.name}</SrOnly>
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      icon="trash"
                      onClick={() =>
                        confirm.open({
                          title: `Hapus kategori "${c.name}"?`,
                          description: "Kategori yang masih dipakai materi atau konten tidak dapat dihapus. Pertimbangkan menonaktifkannya.",
                          confirmLabel: "Hapus",
                          destructive: true,
                          onConfirm: async () => {
                            // 409 when in use: the server message is shown inside the dialog.
                            await adminApi.deleteCategory(c.id).catch((e: unknown) => {
                              if (e instanceof ApiError && e.status === 409 && e.code.startsWith("HTTP_"))
                                throw new ApiError(409, e.code, "Kategori masih dipakai sehingga tidak dapat dihapus. Nonaktifkan saja kategori ini.");
                              throw e;
                            });
                            toast.success("Kategori dihapus.");
                            state.reload();
                          },
                        })
                      }
                    >
                      Hapus<SrOnly>{c.name}</SrOnly>
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        )}
      </AsyncView>
      </TabPanel>
      <FormDialog
        open={editing !== null}
        onClose={() => setEditing(null)}
        title={editing === "new" ? `Tambah kategori ${type === "MARKETPLACE" ? "marketplace" : "belajar"}` : "Ubah kategori"}
        onSubmit={submit}
        onFieldErrors={setErrors}
      >
        {editing === "new" && type === "LEARNING" ? (
          <TextField label="Kode" required value={draft.code} error={errors.code} hint="Contoh: NUMBER, LETTER, VOCABULARY, OBJECT." onChange={(e) => set("code", e.target.value.toUpperCase())} />
        ) : null}
        <TextField
          label="Nama"
          required
          value={draft.name}
          error={errors.name}
          maxLength={100}
          onChange={(e) => {
            const name = e.target.value;
            setDraft((d) => ({ ...d, name, slug: editing === "new" && (d.slug === "" || d.slug === slugify(d.name)) ? slugify(name) : d.slug }));
            setErrors((x) => ({ ...x, name: "" }));
          }}
        />
        <TextField label="Slug" required value={draft.slug} error={errors.slug} maxLength={100} onChange={(e) => set("slug", e.target.value)} />
        <TextField label="Urutan" type="number" inputMode="numeric" value={draft.sort_order} error={errors.sort_order} onChange={(e) => set("sort_order", e.target.value)} />
        <Checkbox label="Aktif" checked={draft.is_active} onChange={(v) => set("is_active", v)} />
      </FormDialog>
      {confirm.element}
    </>
  );
}
