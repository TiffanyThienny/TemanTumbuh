"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { uploadWithProgress } from "@/lib/api/client";
import type { FileKind } from "@/lib/api/types";
import { FILE_RULES, validateFile } from "@/lib/validation/material";
import { formatBytes } from "@/lib/format";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Icon } from "@/components/ui/icon";
import { Checkbox } from "@/components/ui/field";
import { MaterialForm } from "@/components/teacher/material-form";
import { useToast } from "@/components/ui/toast";

const FILE_SLOTS: { kind: FileKind; label: string; icon: string; required?: boolean }[] = [
  { kind: "MAIN", label: "File utama", icon: "upload", required: true },
  { kind: "PREVIEW", label: "Pratinjau", icon: "eye" },
  { kind: "COVER", label: "Sampul", icon: "sparkle" },
];

export default function CreateMaterialPage() {
  const router = useRouter();
  const toast = useToast();
  const [files, setFiles] = useState<Partial<Record<FileKind, File>>>({});
  const [fileErrors, setFileErrors] = useState<Partial<Record<FileKind, string>>>({});
  const [autoSubmit, setAutoSubmit] = useState(true);
  const [uploadStatus, setUploadStatus] = useState<string | null>(null);
  const [dragging, setDragging] = useState<FileKind | null>(null);
  const refs = useRef<Partial<Record<FileKind, HTMLInputElement | null>>>({});

  const pickFile = (kind: FileKind, file: File | undefined) => {
    if (!file) return;
    const err = validateFile(file, kind);
    if (err) {
      setFileErrors((e) => ({ ...e, [kind]: err }));
      return;
    }
    setFileErrors((e) => ({ ...e, [kind]: undefined }));
    setFiles((f) => ({ ...f, [kind]: file }));
  };

  const clearFile = (kind: FileKind) => {
    setFiles((f) => ({ ...f, [kind]: undefined }));
    setFileErrors((e) => ({ ...e, [kind]: undefined }));
    const input = refs.current[kind];
    if (input) input.value = "";
  };

  return (
    <>
      <nav aria-label="Lokasi halaman" className="mb-2 text-sm text-muted">
        <Link href="/teacher/materials" className="hover:text-on-surface hover:underline">
          Materi
        </Link>
        <span aria-hidden="true"> / </span>
        <span className="text-on-surface">Buat materi</span>
      </nav>
      <PageHeader
        title="Buat Materi"
        description="Isi detail, unggah file, lalu simpan. Materi tampil di marketplace setelah disetujui admin."
        actions={
          <LinkButton href="/teacher/materials" variant="secondary" icon="chevronLeft" size="sm">
            Kembali
          </LinkButton>
        }
      />
      <div className="max-w-6xl">
        <MaterialForm
          submitLabel={files.MAIN && autoSubmit ? "Simpan & Ajukan Review" : "Simpan Materi"}
          mainFileReady={Boolean(files.MAIN)}
          filesSection={
            <div className="space-y-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                {FILE_SLOTS.map(({ kind, label, icon, required }) => {
                  const f = files[kind];
                  const err = fileErrors[kind];
                  const main = kind === "MAIN";
                  return (
                    <div
                      key={kind}
                      onDragOver={(e) => {
                        e.preventDefault();
                        setDragging(kind);
                      }}
                      onDragLeave={() => setDragging((d) => (d === kind ? null : d))}
                      onDrop={(e) => {
                        e.preventDefault();
                        setDragging(null);
                        pickFile(kind, e.dataTransfer.files?.[0]);
                      }}
                      className={`flex min-w-0 flex-col rounded-xl border-2 p-4 transition-colors duration-(--tt-motion-fast) ${main ? "sm:col-span-2" : ""} ${
                        dragging === kind
                          ? "border-primary bg-primary-container/60"
                          : f
                            ? "border-primary/40 bg-primary-container/40"
                            : err
                              ? "border-dashed border-error bg-error-container/30"
                              : "border-dashed border-border-strong/60 bg-background"
                      }`}
                    >
                      <div className={`flex min-w-0 gap-3 ${main ? "flex-col items-center py-3 text-center sm:flex-row sm:py-1 sm:text-left" : "items-start"}`}>
                        <span
                          className={`flex shrink-0 items-center justify-center rounded-xl ${main ? "size-12" : "size-10"} ${f ? "bg-primary text-on-primary" : "bg-secondary-container text-on-secondary-container"}`}
                          aria-hidden="true"
                        >
                          <Icon name={f ? "check" : icon} size={main ? 24 : 20} />
                        </span>
                        <div className="min-w-0 flex-1">
                          <p className="text-sm font-bold text-on-surface">
                            {label}
                            {required ? <span className="text-error"> *</span> : <span className="font-normal text-muted"> (opsional)</span>}
                          </p>
                          {f ? (
                            <p className="truncate text-sm text-on-surface" title={f.name}>
                              {f.name} <span className="text-muted">· {formatBytes(f.size)}</span>
                            </p>
                          ) : (
                            <p className="text-xs leading-5 text-muted">
                              {main ? "Seret file ke sini atau pilih dari komputer. " : ""}
                              {FILE_RULES[kind].hint}
                            </p>
                          )}
                          {err ? (
                            <p role="alert" className="mt-1 text-xs font-semibold text-error">
                              {err}
                            </p>
                          ) : null}
                        </div>
                        <div className={`flex shrink-0 items-center gap-1 ${main ? "" : "self-center"}`}>
                          <input
                            ref={(el) => {
                              refs.current[kind] = el;
                            }}
                            type="file"
                            accept={FILE_RULES[kind].accept}
                            className="sr-only"
                            tabIndex={-1}
                            aria-hidden="true"
                            onChange={(e) => pickFile(kind, e.target.files?.[0])}
                          />
                          <Button type="button" size="sm" variant={f || !main ? "secondary" : "primary"} onClick={() => refs.current[kind]?.click()}>
                            {f ? "Ganti" : "Pilih file"}
                            <span className="sr-only"> {label}</span>
                          </Button>
                          {f ? (
                            <Button type="button" size="sm" variant="ghost" icon="trash" onClick={() => clearFile(kind)}>
                              <span className="sr-only">Hapus {label}</span>
                            </Button>
                          ) : null}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>

              {files.MAIN ? (
                <Checkbox
                  label="Langsung ajukan review ke admin"
                  name="auto_submit"
                  description="Setelah file terunggah, materi langsung masuk antrean review."
                  checked={autoSubmit}
                  onChange={setAutoSubmit}
                />
              ) : null}

              {uploadStatus ? (
                <p role="status" className="text-sm font-semibold text-primary">
                  {uploadStatus}
                </p>
              ) : null}
            </div>
          }
          onSubmit={async (body) => {
            const m = await teacherApi.createMaterial(body);
            const selected = (["MAIN", "PREVIEW", "COVER"] as FileKind[]).filter((k) => Boolean(files[k]));
            for (const kind of selected) {
              const file = files[kind];
              if (!file) continue;
              setUploadStatus(`Mengunggah ${kind === "MAIN" ? "file utama" : kind === "PREVIEW" ? "pratinjau" : "sampul"}...`);
              const form = new FormData();
              form.set("kind", kind);
              form.set("file", file);
              await uploadWithProgress(`teacher/materials/${encodeURIComponent(m.id)}/files`, form).promise;
            }
            if (autoSubmit && files.MAIN) {
              setUploadStatus("Mengajukan review ke admin...");
              await teacherApi.submit(m.id);
              toast.success("Materi berhasil dibuat, file diunggah, dan diajukan untuk review.");
            } else if (selected.length > 0) {
              toast.success("Materi dan file berhasil disimpan sebagai draf.");
            } else {
              toast.success("Draf materi disimpan. Unggah file utama sebelum mengajukan review.");
            }
            setUploadStatus(null);
            router.push(`/teacher/materials/${m.id}`);
          }}
        />
      </div>
    </>
  );
}
