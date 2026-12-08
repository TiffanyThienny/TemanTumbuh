"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useRef, useState } from "react";
import { loginSchema } from "@/lib/validation/auth";
import type { FieldErrors } from "@/lib/validation/util";
import { safeNextPath } from "@/lib/auth/route-access";
import type { User } from "@/lib/api/types";
import { useFormValidation } from "@/lib/hooks/use-form-validation";
import { Button } from "@/components/ui/button";
import { PasswordField, TextField, focusFirstInvalid } from "@/components/ui/field";
import { Banner } from "@/components/ui/states";

const REASON_MESSAGES: Record<string, { tone: "info" | "warning" | "error"; text: string }> = {
  expired: { tone: "info", text: "Sesi kamu berakhir. Silakan masuk kembali." },
  parent: { tone: "info", text: "Akun orang tua menggunakan aplikasi Android." },
  suspended: { tone: "error", text: "Akun kamu dinonaktifkan. Hubungi admin TemanTumbuh." },
  forbidden: { tone: "error", text: "Kamu tidak memiliki akses ke halaman tersebut." },
};

/** Maps a failed login response to a friendly form-level message (never raw technical text). */
export function loginErrorMessage(status: number, code: string | undefined): string {
  if (code === "INVALID_CREDENTIALS") return "Email atau kata sandi salah. Periksa kembali lalu coba lagi.";
  if (code === "ACCOUNT_SUSPENDED") return "Akun kamu dinonaktifkan. Hubungi admin TemanTumbuh.";
  if (code === "RATE_LIMITED") return "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi.";
  if (code === "VALIDATION_ERROR") return "Periksa kembali isian yang ditandai.";
  if (status >= 500) return "Layanan sedang tidak dapat diakses. Coba lagi beberapa saat lagi.";
  return "Gagal masuk. Coba lagi.";
}

const INITIAL = { email: "", password: "" };

export function LoginForm() {
  const params = useSearchParams();
  const reason = params.get("reason");
  const resetOk = params.get("reset") === "1";
  const form = useFormValidation(loginSchema, INITIAL);
  const { values, errors } = form;
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const inFlight = useRef(false);
  const formRef = useRef<HTMLFormElement>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (inFlight.current) return; // no double submit (Enter pressed twice, double click)
    setFormError(null);
    const data = form.submit();
    if (!data) {
      focusFirstInvalid(formRef.current);
      return;
    }
    inFlight.current = true;
    setBusy(true);
    try {
      const res = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(data),
      });
      const json = (await res.json().catch(() => null)) as { data?: { user: User }; error?: { code: string; message: string; details?: FieldErrors } } | null;
      if (!res.ok || !json?.data) {
        const details = json?.error?.details;
        if (details && Object.keys(details).length) {
          form.setServerErrors(details);
          focusFirstInvalid(formRef.current);
        }
        setFormError(loginErrorMessage(res.status, json?.error?.code));
        inFlight.current = false;
        setBusy(false);
        return;
      }
      // Full navigation so the server layout and proxy see the new cookies (stays busy until then).
      window.location.assign(safeNextPath(params.get("next"), json.data.user.role));
    } catch {
      setFormError("Server tidak dapat dihubungi. Periksa koneksi internet kamu lalu coba lagi.");
      inFlight.current = false;
      setBusy(false);
    }
  };

  const notice = reason ? REASON_MESSAGES[reason] : undefined;

  return (
    <div className="rounded-2xl border border-border bg-surface p-5 shadow-1 sm:p-8">
      <p className="text-sm font-semibold text-primary">Guru &amp; Admin</p>
      <h1 className="mt-1 font-friendly text-3xl leading-10 font-extrabold">Selamat datang kembali</h1>
      <p className="mt-1 text-on-surface-variant">Masuk ke dasbor Guru atau panel Admin TemanTumbuh.</p>
      {/* Banners carry role="alert"/"status" themselves; no extra aria-live wrapper (double announcement). */}
      <div className="mt-4 space-y-3 empty:hidden">
        {resetOk ? <Banner tone="success">Kata sandi berhasil diperbarui. Silakan masuk dengan kata sandi baru Anda.</Banner> : null}
        {notice ? <Banner tone={notice.tone}>{notice.text}</Banner> : null}
        {formError ? <Banner tone="error">{formError}</Banner> : null}
      </div>
      <form ref={formRef} noValidate onSubmit={submit} className="mt-6 flex flex-col gap-4" aria-busy={busy || undefined}>
        <TextField
          label="Email"
          name="email"
          type="email"
          inputMode="email"
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          enterKeyHint="next"
          required
          value={values.email}
          error={errors.email}
          onChange={(e) => form.setValue("email", e.target.value)}
          onBlur={() => form.blur("email")}
        />
        <PasswordField
          label="Kata sandi"
          name="password"
          autoComplete="current-password"
          enterKeyHint="go"
          required
          value={values.password}
          error={errors.password}
          onChange={(e) => form.setValue("password", e.target.value)}
          onBlur={() => form.blur("password")}
        />
        <Button type="submit" loading={busy} className="mt-2 w-full">
          Masuk
        </Button>
      </form>
      <p className="mt-4 text-sm text-muted">
        Lupa kata sandi?{" "}
        <Link href="/forgot-password" className="tt-link font-medium">
          Reset kata sandi lewat email
        </Link>
      </p>
      <div className="mt-6 border-t border-border pt-4 text-sm">
        <p>
          Guru baru?{" "}
          <Link href="/register" className="tt-link">
            Daftar sebagai guru
          </Link>
        </p>
        <p className="mt-2 text-muted">Orang tua menggunakan aplikasi Android TemanTumbuh.</p>
      </div>
    </div>
  );
}
