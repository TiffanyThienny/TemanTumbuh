"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { PasswordField, TextField } from "@/components/ui/field";
import { Banner } from "@/components/ui/states";
import { PasswordChecklist } from "@/components/ui/password-checklist";
import { passwordError } from "@/lib/validation/password";

export default function ForgotPasswordPage() {
  const router = useRouter();
  const [step, setStep] = useState<"email" | "reset">("email");
  const [email, setEmail] = useState("");
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const sendCode = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setInfo(null);
    const trimmed = email.trim();
    if (!trimmed || !trimmed.includes("@") || !trimmed.includes(".")) {
      setError("Email belum valid. Contoh: nama@email.com");
      return;
    }
    setBusy(true);
    try {
      const res = await fetch("/api/auth/forgot-password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: trimmed }),
      });
      const json = (await res.json().catch(() => null)) as { error?: { message?: string } } | null;
      if (!res.ok) {
        setError(json?.error?.message ?? "Gagal mengirim kode reset.");
        return;
      }
      setInfo("Jika email terdaftar sebagai akun Guru, kode 6 digit telah dikirim ke inbox Anda.");
      setStep("reset");
    } finally {
      setBusy(false);
    }
  };

  const submitReset = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const trimmedEmail = email.trim();
    const trimmedCode = code.trim();
    if (!/^\d{6}$/.test(trimmedCode)) {
      setError("Masukkan 6 digit kode verifikasi dari email.");
      return;
    }
    const pwErr = passwordError(password, trimmedEmail);
    if (pwErr) {
      setError(pwErr);
      return;
    }
    if (password !== confirm) {
      setError("Kata sandi tidak sama.");
      return;
    }
    setBusy(true);
    try {
      const res = await fetch("/api/auth/reset-password", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: trimmedEmail, code: trimmedCode, password }),
      });
      const json = (await res.json().catch(() => null)) as { error?: { message?: string } } | null;
      if (!res.ok) {
        setError(json?.error?.message ?? "Gagal mereset kata sandi.");
        return;
      }
      router.push("/login?reset=1");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="rounded-xl border border-border bg-surface p-5 shadow-1 sm:p-8">
      <h1 className="text-2xl leading-8 font-bold">Lupa kata sandi</h1>
      <p className="mt-1 text-on-surface-variant">
        {step === "email"
          ? "Masukkan email akun Guru Anda untuk menerima kode reset 6 digit."
          : "Masukkan kode 6 digit dari email beserta kata sandi baru Anda."}
      </p>

      <div className="mt-4 space-y-3 empty:hidden">
        {error ? <Banner tone="error">{error}</Banner> : null}
        {info ? <Banner tone="success">{info}</Banner> : null}
      </div>

      {step === "email" ? (
        <form onSubmit={sendCode} className="mt-5 space-y-4">
          <TextField
            label="Email"
            name="email"
            type="email"
            required
            autoComplete="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
          <Button type="submit" loading={busy} className="w-full">
            Kirim kode reset
          </Button>
        </form>
      ) : (
        <form onSubmit={submitReset} className="mt-5 space-y-4">
          <TextField
            label="Kode 6 digit"
            name="code"
            inputMode="numeric"
            maxLength={6}
            required
            value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
          />
          <PasswordField
            label="Kata sandi baru"
            name="password"
            required
            autoComplete="new-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <PasswordChecklist id="reset-pw-rules" password={password} email={email} className="-mt-2" />
          <PasswordField
            label="Ulangi kata sandi baru"
            name="confirm"
            required
            autoComplete="new-password"
            value={confirm}
            onChange={(e) => setConfirm(e.target.value)}
          />
          <Button type="submit" loading={busy} className="w-full">
            Simpan kata sandi baru
          </Button>
          <button type="button" onClick={() => setStep("email")} className="tt-link text-sm">
            Kirim ulang kode ke email lain
          </button>
        </form>
      )}

      <p className="mt-6 border-t border-border pt-4 text-sm">
        Sudah ingat kata sandi?{" "}
        <Link href="/login" className="tt-link">
          Kembali ke Masuk
        </Link>
      </p>
    </div>
  );
}
