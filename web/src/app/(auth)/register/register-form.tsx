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
import { PASSWORD_HINT } from "@/lib/validation/password";
import { PHONE_HINT } from "@/lib/validation/phone";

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

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (inFlight.current) return;
    setFormError(null);
    if (!form.submit()) {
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
          Terima kasih sudah mendaftar. Admin TemanTumbuh akan meninjau data kamu. Sambil menunggu, kamu bisa melengkapi profil dan menyiapkan draf materi.
        </p>
        <LinkButton href="/teacher/dashboard" className="mt-6">
          Ke Dasbor Guru
        </LinkButton>
      </div>
    );
  }

  // Summary only after a submit attempt (on-blur errors stay next to their field).
  const summaryErrors = form.submitted ? errors : {};

  return (
    <div className="rounded-xl border border-border bg-surface p-5 shadow-1 sm:p-8">
      <h1 className="text-2xl leading-8 font-bold">Daftar sebagai guru</h1>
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
            hint={PASSWORD_HINT}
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
        </FormSection>

        <FormSection title="Persetujuan">
          <Checkbox
            name="terms"
            required
            label="Saya menyetujui syarat dan ketentuan serta kebijakan privasi TemanTumbuh."
            checked={values.terms}
            error={errors.terms}
            onChange={(v) => {
              form.setValue("terms", v);
              form.touch("terms");
            }}
          />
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
    </div>
  );
}
