"use client";

import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { teacherApi } from "@/lib/api/teacher";
import { uploadWithProgress } from "@/lib/api/client";
import type { FileKind } from "@/lib/api/types";
import { FILE_RULES, validateFile } from "@/lib/validation/material";
import { formatBytes } from "@/lib/format";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { MaterialForm } from "@/components/teacher/material-form";
import { useToast } from "@/components/ui/toast";

const FILE_SLOTS: { kind: FileKind; label: string; required?: boolean }[] = [
  { kind: "MAIN", label: "File utama", required: true },
  { kind: "PREVIEW", label: "Pratinjau (opsional)" },
  { kind: "COVER", label: "Sampul (opsional)" },
];

export default function CreateMaterialPage() {
  const router = useRouter();
  const toast = useToast();
  const [files, setFiles] = useState<Partial<Record<FileKind, File>>>({});
  const [fileErrors, setFileErrors] = useState<Partial<Record<FileKind, string>>>({});
  const [autoSubmit, setAutoSubmit] = useState(true);
  const [uploadStatus, setUploadStatus] = useState<string | null>(null);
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
      <PageHeader
        title="Buat Materi"
        description="Isi detail materi dan unggah file PDF/video langsung dalam satu halaman."
        actions={
          <LinkButton href="/teacher/materials" variant="secondary" icon="chevronLeft">
            Kembali
          </LinkButton>
        }
      />
      <div className="max-w-4xl">
        <MaterialForm
          submitLabel={files.MAIN && autoSubmit ? "Simpan & Ajukan Review" : "Simpan Materi"}
          filesSection={
            <div className="space-y-3">
              <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
                {FILE_SLOTS.map(({ kind, label, required }) => {
                  const f = files[kind];
                  const err = fileErrors[kind];
                  return (
                    <div
                      key={kind}
                      className={`flex flex-col justify-between rounded-lg border p-3.5 transition-colors ${
                        f ? "border-primary/40 bg-secondary-container/25" : "border-dashed border-border bg-surface-variant/20"
                      }`}
                    >
                      <div className="space-y-1">
                        <div className="flex items-center justify-between gap-2">
                          <p className="text-sm font-semibold text-on-surface">
                            {label}
                            {required ? <span className="text-error"> *</span> : null}
                          </p>
                          {f ? (
                            <Badge tone="success" icon="check">
                              Siap
                            </Badge>
                          ) : null}
                        </div>
                        <p className="text-xs leading-relaxed text-muted">{FILE_RULES[kind].hint}</p>
                        {f ? (
                          <p className="truncate pt-1 text-xs font-medium text-on-surface" title={f.name}>
                            {f.name} ({formatBytes(f.size)})
                          </p>
                        ) : null}
                        {err ? (
                          <p role="alert" className="pt-1 text-xs font-medium text-error">
                            {err}
                          </p>
                        ) : null}
                      </div>

                      <div className="mt-3 flex items-center gap-2">
                        <input
                          ref={(el) => {
                            refs.current[kind] = el;
                          }}
                          type="file"
                          accept={FILE_RULES[kind].accept}
                          className="sr-only"
                          onChange={(e) => pickFile(kind, e.target.files?.[0])}
                        />
                        <Button
                          type="button"
                          size="sm"
                          variant={f ? "secondary" : "primary"}
                          icon="upload"
                          className="flex-1"
                          onClick={() => refs.current[kind]?.click()}
                        >
                          {f ? "Ganti" : "Pilih File"}
                        </Button>
                        {f ? (
                          <Button type="button" size="sm" variant="ghost" icon="trash" onClick={() => clearFile(kind)}>
                            <span className="sr-only">Hapus {label}</span>
                          </Button>
                        ) : null}
                      </div>
                    </div>
                  );
                })}
              </div>

              {files.MAIN ? (
                <label className="flex cursor-pointer items-center gap-2 pt-1 text-sm">
                  <input
                    type="checkbox"
                    checked={autoSubmit}
                    onChange={(e) => setAutoSubmit(e.target.checked)}
                    className="h-4 w-4 accent-primary"
                  />
                  <span>Langsung ajukan ke admin untuk review setelah file terunggah</span>
                </label>
              ) : null}

              {uploadStatus ? <p className="text-xs font-medium text-primary">{uploadStatus}</p> : null}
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
