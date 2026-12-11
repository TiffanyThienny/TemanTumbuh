"use client";

import Link from "next/link";
import { useRef, useState, type ReactNode } from "react";
import { teacherRegisterSchema } from "@/lib/validation/auth";
import type { FieldErrors } from "@/lib/validation/util";
import { useFormValidation } from "@/lib/hooks/use-form-validation";
import { Button, LinkButton } from "@/components/ui/button";
import { Checkbox, FormErrorSummary, PasswordField, TagsField, TextArea, TextField, focusFirstInvalid } from "@/components/ui/field";
import { Banner } from "@/components/ui/states";
import { Icon } from "@/components/ui/icon";
import { PasswordChecklist } from "@/components/ui/password-checklist";
import { PHONE_HINT } from "@/lib/validation/phone";
import { FILE_RULES, validateFile } from "@/lib/validation/material";
import { uploadWithProgress } from "@/lib/api/client";
import { formatBytes } from "@/lib/format";

const INITIAL = { name: "", email: "", password: "", confirm_password: "", phone: "", bio: "", expertise: [] as string[], terms: false };

/** Visible labels, used by the error summary. */
const LABELS: Record<string, string> = {
  name: "Nama lengkap",
  email: "Email",
  phone: "Nomor HP",
  password: "Kata sandi",
  confirm_password: "Ulangi kata sandi",
  expertise: "Keahlian",
  bio: "Bio singkat",
  terms: "Persetujuan",
};

/** Maps a failed registration to field errors and/or a friendly form-level message. */
export function registerErrorResult(status: number, error: { code?: string; details?: FieldErrors } | undefined): { fields: FieldErrors; form: string | null } {
  if (error?.code === "EMAIL_TAKEN") return { fields: { email: "Email sudah terdaftar. Gunakan email lain atau masuk." }, form: null };
  if (error?.details && Object.keys(error.details).length) return { fields: error.details, form: "Periksa kembali isian yang ditandai." };
  if (error?.code === "RATE_LIMITED") return { fields: {}, form: "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi." };
  if (status >= 500) return { fields: {}, form: "Layanan sedang tidak dapat diakses. Coba lagi beberapa saat lagi." };
  return { fields: {}, form: "Pendaftaran belum berhasil. Coba lagi." };
}

function FormSection({ title, description, children }: { title: string; description?: string; children: ReactNode }) {
  return (
    <fieldset className="flex min-w-0 flex-col gap-4 border-t border-border pt-5 first-of-type:border-t-0 first-of-type:pt-0">
      <legend className="mb-1 w-full">
        <span className="block text-base leading-6 font-semibold">{title}</span>
        {description ? <span className="mt-0.5 block text-sm text-muted">{description}</span> : null}
      </legend>
      {children}
    </fieldset>
  );
}

export function RegisterForm() {
  const form = useFormValidation(teacherRegisterSchema, INITIAL);
  const { values, errors } = form;
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const inFlight = useRef(false);
  const formRef = useRef<HTMLFormElement>(null);
  const docInputRef = useRef<HTMLInputElement>(null);
  const [legalOpen, setLegalOpen] = useState<"terms" | "privacy" | null>(null);
  const [legalOpened, setLegalOpened] = useState(false);
  const [docFile, setDocFile] = useState<File | null>(null);
  const [docError, setDocError] = useState<string | null>(null);

  const openLegal = (tab: "terms" | "privacy") => {
    setLegalOpened(true);
    setLegalOpen(tab);
  };

  const pickDoc = (file: File | undefined) => {
    if (!file) return;
    const err = validateFile(file, "VERIFICATION");
    if (err) {
      setDocError(err);
      return;
    }
    setDocError(null);
    setDocFile(file);
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (inFlight.current) return;
    setFormError(null);
    const formOk = form.submit();
    if (!docFile) setDocError("Unggah dokumen verifikasi (KTP/Ijazah/Sertifikat) terlebih dahulu.");
    if (!formOk || !docFile) {
      focusFirstInvalid(formRef.current);
      return;
    }
    inFlight.current = true;
    setBusy(true);
    try {
      const res = await fetch("/api/auth/register", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(values),
      });
      const json = (await res.json().catch(() => null)) as { error?: { code: string; message: string; details?: FieldErrors } } | null;
      if (!res.ok) {
        const r = registerErrorResult(res.status, json?.error);
        form.setServerErrors(r.fields);
        setFormError(r.form);
        focusFirstInvalid(formRef.current);
        return;
      }
      const fd = new FormData();
      fd.set("note", values.bio.trim() || "Pendaftaran guru baru");
      fd.set("document", docFile);
      await uploadWithProgress("teacher/verification", fd).promise;
      setDone(true);
    } catch {
      setFormError("Server tidak dapat dihubungi. Periksa koneksi internet kamu lalu coba lagi.");
    } finally {
      inFlight.current = false;
      setBusy(false);
    }
  };

  if (done) {
    return (
      <div className="rounded-xl border border-border bg-surface p-6 text-center shadow-1 sm:p-8" role="status">
        <span className="mx-auto flex size-16 items-center justify-center rounded-full bg-warning-container text-on-warning-container">
          <Icon name="schedule" size={32} />
        </span>
        <h1 className="mt-4 text-2xl leading-8 font-bold">Akun menunggu verifikasi admin</h1>
        <p className="mt-2 text-on-surface-variant">
          Terima kasih sudah mendaftar dan mengunggah dokumen verifikasi. Admin TemanTumbuh akan meninjau pengajuan kamu sebelum dasbor guru dibuka.
        </p>
        <LinkButton href="/teacher/profile" className="mt-6">
          Lihat Status Verifikasi
        </LinkButton>
      </div>
    );
  }

  // Summary only after a submit attempt (on-blur errors stay next to their field).
  const summaryErrors = form.submitted ? errors : {};

  return (
    <div className="rounded-2xl border border-border bg-surface p-5 shadow-1 sm:p-8">
      <p className="text-sm font-semibold text-primary">Untuk guru PAUD</p>
      <h1 className="mt-1 font-friendly text-3xl leading-10 font-extrabold">Daftar sebagai guru</h1>
      <p className="mt-1 text-on-surface-variant">
        Akun guru diverifikasi oleh admin sebelum materi dan layanan konsultasi bisa tayang. Orang tua mendaftar melalui aplikasi Android.
      </p>
      <p className="mt-2 text-sm text-muted">
        Isian bertanda <span className="text-error">*</span> wajib diisi.
      </p>
      <form ref={formRef} noValidate onSubmit={submit} className="mt-6 flex flex-col gap-6" aria-busy={busy || undefined}>
        {/* No extra aria-live wrapper: the summary and the error banner are role="alert" themselves
            (a live region around them made some screen readers announce twice). */}
        <div className="space-y-3 empty:hidden">
          <FormErrorSummary errors={summaryErrors} labels={LABELS} />
          {formError ? <Banner tone="error">{formError}</Banner> : null}
        </div>

        <FormSection title="Data diri" description="Nama dan kontak yang dilihat admin saat verifikasi.">
          <TextField
            label="Nama lengkap"
            name="name"
            required
            autoComplete="name"
            enterKeyHint="next"
            value={values.name}
            error={errors.name}
            onChange={(e) => form.setValue("name", e.target.value)}
            onBlur={() => form.blur("name")}
          />
          <TextField
            label="Email"
            name="email"
            type="email"
            inputMode="email"
            autoCapitalize="none"
            spellCheck={false}
            required
            autoComplete="email"
            enterKeyHint="next"
            value={values.email}
            error={errors.email}
            onChange={(e) => form.setValue("email", e.target.value)}
            onBlur={() => form.blur("email")}
          />
          <TextField
            label="Nomor HP"
            name="phone"
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            enterKeyHint="next"
            value={values.phone}
            error={errors.phone}
            hint={PHONE_HINT}
            onChange={(e) => form.setValue("phone", e.target.value)}
            onBlur={() => form.blur("phone")}
          />
        </FormSection>

        <FormSection title="Keamanan akun">
          <PasswordField
            label="Kata sandi"
            name="password"
            required
            autoComplete="new-password"
            enterKeyHint="next"
            aria-describedby="password-rules"
            value={values.password}
            error={errors.password}
            onChange={(e) => form.setValue("password", e.target.value)}
            onBlur={() => form.blur("password")}
          />
          <PasswordChecklist id="password-rules" password={values.password} email={values.email} className="-mt-2" />
          <PasswordField
            label="Ulangi kata sandi"
            name="confirm_password"
            required
            autoComplete="new-password"
            enterKeyHint="next"
            value={values.confirm_password}
            error={errors.confirm_password}
            onChange={(e) => form.setValue("confirm_password", e.target.value)}
            onBlur={() => form.blur("confirm_password")}
          />
        </FormSection>

        <FormSection title="Profil mengajar" description="Opsional. Bisa dilengkapi nanti di halaman Profil.">
          <TagsField
            label="Keahlian"
            name="expertise"
            values={values.expertise}
            onChange={(v) => {
              form.setValue("expertise", v);
              form.touch("expertise");
            }}
            error={errors.expertise}
            placeholder="Contoh: Calistung"
          />
          <TextArea
            label="Bio singkat"
            name="bio"
            value={values.bio}
            error={errors.bio}
            maxLength={2000}
            rows={4}
            onChange={(e) => form.setValue("bio", e.target.value)}
            onBlur={() => form.blur("bio")}
          />
          <div className="rounded-lg border border-border p-3">
            <p className="text-sm font-medium">
              Dokumen verifikasi (KTP / Ijazah / Sertifikat) <span className="text-error">*</span>
            </p>
            <p className="mt-0.5 text-xs text-muted">{FILE_RULES.VERIFICATION.hint}</p>
            <input
              ref={docInputRef}
              type="file"
              accept={FILE_RULES.VERIFICATION.accept}
              className="sr-only"
              onChange={(e) => pickDoc(e.target.files?.[0])}
            />
            <div className="mt-2 flex flex-wrap items-center gap-2">
              <Button type="button" size="sm" variant="secondary" icon="upload" onClick={() => docInputRef.current?.click()}>
                {docFile ? "Ganti Dokumen" : "Pilih Dokumen"}
              </Button>
              {docFile ? (
                <span className="text-xs text-on-surface-variant">
                  {docFile.name} ({formatBytes(docFile.size)})
                </span>
              ) : null}
            </div>
            {docError ? (
              <p role="alert" className="mt-1.5 text-xs font-medium text-error">
                {docError}
              </p>
            ) : null}
          </div>
        </FormSection>

        <FormSection title="Persetujuan">
          <div className="space-y-2">
            <Checkbox
              name="terms"
              required
              disabled={!legalOpened}
              label="Saya sudah membaca dan menyetujui Syarat & Ketentuan serta Kebijakan Privasi TemanTumbuh."
              checked={values.terms}
              error={errors.terms}
              onChange={(v) => {
                form.setValue("terms", v);
                form.touch("terms");
              }}
            />
            <div className="flex flex-wrap items-center gap-3 pl-7 text-xs">
              {!legalOpened ? (
                <span className="text-muted">Buka dan baca dulu sebelum mencentang:</span>
              ) : null}
              <button type="button" onClick={() => openLegal("terms")} className="tt-link font-medium">
                Baca Syarat &amp; Ketentuan
              </button>
              <button type="button" onClick={() => openLegal("privacy")} className="tt-link font-medium">
                Baca Kebijakan Privasi
              </button>
            </div>
          </div>
        </FormSection>

        <Button type="submit" loading={busy} className="w-full">
          Daftar
        </Button>
      </form>
      <p className="mt-6 border-t border-border pt-4 text-sm">
        Sudah punya akun?{" "}
        <Link href="/login" className="tt-link">
          Masuk
        </Link>
      </p>

      {legalOpen ? (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={legalOpen === "terms" ? "Syarat & Ketentuan" : "Kebijakan Privasi"}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
        >
          <div className="max-h-[85vh] w-full max-w-lg overflow-hidden rounded-xl border border-border bg-surface shadow-lg">
            <div className="flex items-center justify-between border-b border-border px-5 py-3">
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => setLegalOpen("terms")}
                  className={`rounded-md px-3 py-1.5 text-sm font-medium ${legalOpen === "terms" ? "bg-primary text-on-primary" : "text-muted hover:bg-surface-variant"}`}
                >
                  Syarat &amp; Ketentuan
                </button>
                <button
                  type="button"
                  onClick={() => setLegalOpen("privacy")}
                  className={`rounded-md px-3 py-1.5 text-sm font-medium ${legalOpen === "privacy" ? "bg-primary text-on-primary" : "text-muted hover:bg-surface-variant"}`}
                >
                  Kebijakan Privasi
                </button>
              </div>
              <button
                type="button"
                onClick={() => setLegalOpen(null)}
                className="rounded-md px-2 py-1 text-sm text-muted hover:bg-surface-variant"
              >
                Tutup
              </button>
            </div>
            <div className="max-h-[60vh] space-y-3 overflow-y-auto px-5 py-4 text-sm leading-relaxed text-on-surface">
              {legalOpen === "terms" ? (
                <>
                  <p className="text-xs text-muted">Draf. Teks ini masih ditinjau dan akan diganti dengan versi final.</p>
                  <h3 className="font-semibold">1. Tentang TemanTumbuh</h3>
                  <p>TemanTumbuh membantu orang tua mendampingi anak belajar di rumah bersama guru terverifikasi.</p>
                  <h3 className="font-semibold">2. Akun Guru &amp; Verifikasi</h3>
                  <p>Akun guru harus diverifikasi oleh Admin sebelum dapat mengelola materi, jadwal, atau sesi konsultasi.</p>
                  <h3 className="font-semibold">3. Materi &amp; Konsultasi</h3>
                  <p>Materi yang diunggah akan ditinjau Admin terlebih dahulu. Ada dua jenis konsultasi, Chat dan Video Call (VC), dan keduanya berlangsung di dalam TemanTumbuh. Video Call hanya bisa dibuka dari TemanTumbuh oleh guru dan orang tua pada pemesanan tersebut.</p>
                  <h3 className="font-semibold">4. Semua Dilakukan di Dalam TemanTumbuh</h3>
                  <p>Semua konsultasi, komunikasi dengan orang tua, dan pembayaran wajib dilakukan di dalam TemanTumbuh. Guru dilarang memindahkan sesi ke aplikasi atau tautan lain (misalnya WhatsApp, Zoom atau Google Meet), membagikan atau meminta nomor telepon, email, akun media sosial atau tautan pertemuan, serta menerima pembayaran di luar TemanTumbuh. Pelanggaran dapat membuat akun guru dibatasi atau dinonaktifkan dan pendapatan yang terkait ditahan.</p>
                  <h3 className="font-semibold">5. Perubahan</h3>
                  <p>Syarat ini dapat diperbarui sewaktu-waktu dan perubahan penting akan diberitahukan di aplikasi.</p>
                </>
              ) : (
                <>
                  <p className="text-xs text-muted">Draf. Teks ini masih ditinjau dan akan diganti dengan versi final.</p>
                  <h3 className="font-semibold">1. Data yang Kami Simpan</h3>
                  <p>Nama, email, nomor HP (opsional), keahlian, bio, serta dokumen verifikasi guru.</p>
                  <h3 className="font-semibold">2. Penggunaan Data</h3>
                  <p>Untuk verifikasi akun guru, penayangan profil dan materi ke orang tua, konsultasi, serta pencairan pendapatan.</p>
                  <h3 className="font-semibold">3. Hak Anda</h3>
                  <p>Anda dapat memperbarui profil dan data akun Anda melalui halaman Profil setelah masuk.</p>
                  <h3 className="font-semibold">4. Kontak</h3>
                  <p>Hubungi admin TemanTumbuh jika ada pertanyaan terkait privasi.</p>
                </>
              )}
            </div>
            <div className="flex justify-end border-t border-border px-5 py-3">
              <Button type="button" onClick={() => setLegalOpen(null)}>
                Saya Mengerti
              </Button>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
}
