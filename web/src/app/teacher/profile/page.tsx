"use client";

import { useRef, useState } from "react";
import Image from "next/image";
import { teacherApi } from "@/lib/api/teacher";
import { resolveFileUrl, uploadWithProgress } from "@/lib/api/client";
import { errorMessage } from "@/lib/api/errors";
import { useApi } from "@/lib/hooks/use-api";
import type { TeacherProfile } from "@/lib/api/types";
import { teacherProfileSchema, verificationSchema } from "@/lib/validation/forms";
import { safeParseForm, serverFieldErrors, type FieldErrors } from "@/lib/validation/util";
import { validateFile, FILE_RULES } from "@/lib/validation/material";
import { formatBytes, formatDateTime } from "@/lib/format";
import { AsyncView, Banner } from "@/components/ui/states";
import { PageHeader } from "@/components/ui/layout";
import { Button, LinkButton } from "@/components/ui/button";
import { StatusBadge } from "@/components/ui/badge";
import { FormErrorSummary, TagsField, TextArea, focusFirstInvalid } from "@/components/ui/field";
import { FileUpload } from "@/components/ui/file-upload";
import { Icon } from "@/components/ui/icon";
import { useToast } from "@/components/ui/toast";
import { FormSection } from "@/components/teacher/material-form";

function ProfileForm({ profile, onSaved }: { profile: TeacherProfile; onSaved: () => void }) {
  const toast = useToast();
  const [v, setV] = useState({
    bio: profile.bio ?? "",
    expertise: profile.expertise ?? [],
    languages: profile.languages ?? [],
    qualifications: profile.qualifications ?? "",
  });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [busy, setBusy] = useState(false);
  const form = useRef<HTMLFormElement>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const r = safeParseForm(teacherProfileSchema, v);
    if (!r.ok) {
      setErrors(r.errors);
      focusFirstInvalid(form.current);
      return;
    }
    setBusy(true);
    try {
      await teacherApi.updateProfile(r.data);
      setErrors({});
      toast.success("Profil disimpan.");
      onSaved();
    } catch (err) {
      setErrors(serverFieldErrors(err) ?? {});
      toast.error(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form ref={form} noValidate onSubmit={submit} className="flex flex-col gap-4">
      <FormErrorSummary errors={errors} labels={{ bio: "Bio", expertise: "Keahlian", languages: "Bahasa", qualifications: "Kualifikasi" }} />
      <FormSection step={3} title="Profil publik" description="Dilihat orang tua saat memilih guru konsultasi.">
        <TextArea label="Bio" name="bio" rows={5} value={v.bio} maxLength={2000} error={errors.bio} hint="Ceritakan pengalaman mengajar kamu untuk orang tua." onChange={(e) => setV({ ...v, bio: e.target.value })} />
        <TagsField label="Keahlian" name="expertise" values={v.expertise} error={errors.expertise} onChange={(x) => setV({ ...v, expertise: x })} placeholder="Contoh: Membaca permulaan" />
        <TagsField label="Bahasa" name="languages" values={v.languages} error={errors.languages} onChange={(x) => setV({ ...v, languages: x })} placeholder="Contoh: Indonesia" />
        <TextArea label="Kualifikasi" name="qualifications" rows={4} value={v.qualifications} maxLength={2000} error={errors.qualifications} hint="Pendidikan, sertifikat, atau pengalaman yang relevan." onChange={(e) => setV({ ...v, qualifications: e.target.value })} />
        <div className="flex justify-end">
          <Button type="submit" loading={busy}>
            Simpan Profil
          </Button>
        </div>
      </FormSection>
    </form>
  );
}

function VerificationResubmit({ onDone }: { onDone: () => void }) {
  const toast = useToast();
  const [note, setNote] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [progress, setProgress] = useState<number | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (progress !== null) return;
    const r = safeParseForm(verificationSchema, { note });
    const errs: FieldErrors = r.ok ? {} : r.errors;
    if (file) {
      const fe = validateFile(file, "VERIFICATION");
      if (fe) errs.document = fe;
    }
    setErrors(errs);
    if (Object.keys(errs).length) return;
    const fd = new FormData();
    fd.set("note", note.trim());
    if (file) fd.set("document", file);
    setProgress(0);
    try {
      await uploadWithProgress("teacher/verification", fd, setProgress).promise;
      toast.success("Pengajuan verifikasi dikirim. Status kembali menjadi Menunggu Verifikasi.");
      onDone();
    } catch (err) {
      setErrors(serverFieldErrors(err) ?? {});
      toast.error(errorMessage(err));
    } finally {
      setProgress(null);
    }
  };

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-4">
      <TextArea
        label="Catatan untuk admin"
        required
        value={note}
        error={errors.note}
        maxLength={1000}
        hint="Jelaskan apa yang sudah kamu perbaiki."
        onChange={(e) => {
          setNote(e.target.value);
          setErrors((x) => ({ ...x, note: "" }));
        }}
      />
      <div className="flex flex-col gap-1.5">
        <label htmlFor="verif-doc" className="text-sm font-semibold">
          Dokumen pendukung
        </label>
        <input
          ref={fileInput}
          id="verif-doc"
          type="file"
          accept={FILE_RULES.VERIFICATION.accept}
          aria-describedby={errors.document ? "verif-doc-err verif-doc-hint" : "verif-doc-hint"}
          aria-invalid={errors.document ? true : undefined}
          disabled={progress !== null}
          onChange={(e) => {
            setFile(e.target.files?.[0] ?? null);
            setErrors((x) => ({ ...x, document: "" }));
          }}
          className="min-h-control text-sm file:mr-3 file:h-control-sm file:cursor-pointer file:rounded-md file:border file:border-border-strong file:bg-surface file:px-3 file:font-semibold file:text-primary hover:file:bg-surface-variant disabled:cursor-not-allowed"
        />
        <p id="verif-doc-hint" className="text-xs text-muted">
          Opsional. {FILE_RULES.VERIFICATION.hint}
        </p>
        {file ? (
          <p className="flex flex-wrap items-center gap-2 text-xs text-on-surface-variant">
            <Icon name="check" size={16} />
            <span className="break-all">
              Dipilih: {file.name} ({formatBytes(file.size)})
            </span>
            <Button
              size="sm"
              variant="ghost"
              disabled={progress !== null}
              onClick={() => {
                setFile(null);
                if (fileInput.current) fileInput.current.value = "";
              }}
            >
              Hapus pilihan
            </Button>
          </p>
        ) : null}
        {errors.document ? (
          <p id="verif-doc-err" className="flex items-start gap-1 text-xs text-error">
            <Icon name="error" size={16} className="mt-px shrink-0" />
            <span>{errors.document}</span>
          </p>
        ) : null}
      </div>
      {progress !== null ? (
        <div className="flex items-center gap-2" aria-live="polite">
          <progress max={100} value={progress} aria-label="Mengunggah dokumen" className="h-2 w-full accent-primary" />
          <span className="text-xs tabular-nums">{progress}%</span>
        </div>
      ) : null}
      <div>
        <Button type="submit" loading={progress !== null}>
          Ajukan Ulang Verifikasi
        </Button>
      </div>
    </form>
  );
}

export default function TeacherProfilePage() {
  const toast = useToast();
  const state = useApi((s) => teacherApi.profile(s), []);

  return (
    <>
      <PageHeader title="Profil" description="Profil publik yang dilihat orang tua di aplikasi, dan status verifikasi akun kamu." badge={state.data ? <StatusBadge domain="verification" value={state.data.verification_status} /> : null} />
      <AsyncView state={state}>
        {(p) => (
          <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_340px]">
            <div className="min-w-0 space-y-4">
              <FormSection step={1} title="Status verifikasi" as="div">
                {p.verification_status === "REJECTED" ? (
                  <>
                    <Banner tone="error">Verifikasi ditolak. Alasan: {p.rejection_reason ?? "Tidak ada alasan yang dicatat."}</Banner>
                    <VerificationResubmit onDone={state.reload} />
                  </>
                ) : p.verification_status === "PENDING" ? (
                  <Banner tone="warning">Akun menunggu verifikasi admin. Kamu akan menerima notifikasi setelah ditinjau.</Banner>
                ) : (
                  <Banner tone="success">Terverifikasi sejak {formatDateTime(p.verified_at)}.</Banner>
                )}
              </FormSection>
              <FormSection step={2} title="Foto profil" as="div" description="Foto yang jelas membantu orang tua mengenali kamu.">
                <div className="flex flex-wrap items-start gap-4">
                  {p.photo_url ? (
                    <Image src={resolveFileUrl(p.photo_url) ?? ""} alt="Foto profil saat ini" width={72} height={72} unoptimized className="h-[72px] w-[72px] rounded-full object-cover" />
                  ) : (
                    <span className="flex h-[72px] w-[72px] shrink-0 items-center justify-center rounded-full bg-secondary-container text-on-secondary-container" aria-hidden="true">
                      <Icon name="user" size={32} />
                    </span>
                  )}
                  <div className="min-w-0 flex-1">
                    {!p.photo_url ? <p className="mb-2 text-sm text-muted">Belum ada foto profil.</p> : null}
                    <FileUpload label={p.photo_url ? "Ganti foto profil" : "Unggah foto profil"} path="teacher/profile/photo" rule="PHOTO" buttonLabel={p.photo_url ? "Ganti Foto" : "Unggah Foto"} onUploaded={() => { toast.success("Foto profil diperbarui."); state.reload(); }} />
                  </div>
                </div>
              </FormSection>
              <ProfileForm key={JSON.stringify([p.bio, p.expertise, p.languages, p.qualifications])} profile={p} onSaved={state.reload} />
              <FormSection step={4} title="Harga konsultasi" as="div">
                <p className="text-sm text-muted">Harga diatur per layanan konsultasi.</p>
                <div>
                  <LinkButton href="/teacher/consultations" variant="secondary" size="sm">
                    Kelola Layanan
                  </LinkButton>
                </div>
              </FormSection>
              <FormSection step={5} title="Info pencairan" as="div">
                <p className="text-sm text-muted">
                  Data rekening pencairan belum dapat diatur di sini. Pada fase ini pencairan diproses admin sebagai simulasi; tidak ada dana yang ditransfer.
                </p>
              </FormSection>
            </div>
            <aside aria-label="Pratinjau profil" className="h-fit rounded-lg bg-surface p-4 shadow-1 xl:sticky xl:top-20">
              <p className="mb-3 text-xs font-semibold text-muted">Pratinjau tampilan untuk orang tua</p>
              <div className="flex items-center gap-3">
                {p.photo_url ? (
                  <Image src={resolveFileUrl(p.photo_url) ?? ""} alt={`Foto ${p.name}`} width={72} height={72} unoptimized className="h-[72px] w-[72px] rounded-full object-cover" />
                ) : (
                  <span className="flex h-[72px] w-[72px] items-center justify-center rounded-full bg-secondary-container text-xl font-bold text-on-secondary-container" aria-hidden="true">
                    {p.name.slice(0, 1).toUpperCase()}
                  </span>
                )}
                <div>
                  <p className="font-semibold">{p.name}</p>
                  <p className="text-xs text-muted">
                    {p.rating_count > 0 ? `Rating ${p.rating_avg?.toFixed(1)} dari ${p.rating_count} ulasan` : "Belum ada ulasan"}
                  </p>
                </div>
              </div>
              {p.expertise.length ? (
                <ul className="mt-3 flex flex-wrap gap-1.5">
                  {p.expertise.map((x) => (
                    <li key={x} className="rounded-full bg-primary-container px-2.5 py-0.5 text-xs font-semibold text-on-primary-container">
                      {x}
                    </li>
                  ))}
                </ul>
              ) : null}
              <p className="mt-3 text-sm whitespace-pre-line">{p.bio || "Belum ada bio."}</p>
            </aside>
          </div>
        )}
      </AsyncView>
    </>
  );
}
