"use client";

import { useState, type FormEvent } from "react";
import { adminApi } from "@/lib/api/admin";
import { formatNumber } from "@/lib/format";
import { NotificationCenter } from "@/components/notifications/notification-center";
import { PageHeader } from "@/components/ui/layout";
import { Button } from "@/components/ui/button";
import { SelectField, TextArea, TextField } from "@/components/ui/field";
import { Banner } from "@/components/ui/states";
import { useConfirm } from "@/components/ui/dialog";
import { useToast } from "@/components/ui/toast";
import { Section } from "@/components/admin/common";

type Audience = "PARENT" | "TEACHER" | "ALL";
const AUDIENCE_LABEL: Record<Audience, string> = { PARENT: "Semua orang tua", TEACHER: "Semua guru", ALL: "Semua pengguna" };

function BroadcastForm() {
  const toast = useToast();
  const confirm = useConfirm();
  const [audience, setAudience] = useState<Audience>("ALL");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [errors, setErrors] = useState<{ title?: string; body?: string }>({});
  const [result, setResult] = useState<number | null>(null);
  const [sent, setSent] = useState(false);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (title.trim().length < 3) errs.title = "Judul wajib diisi, minimal 3 karakter.";
    if (body.trim().length < 3) errs.body = "Isi pesan wajib diisi, minimal 3 karakter.";
    setErrors(errs);
    if (errs.title || errs.body) return;
    confirm.open({
      title: "Kirim pengumuman?",
      description: (
        <div className="space-y-1">
          <p>
            Pengumuman akan dikirim ke <strong>{AUDIENCE_LABEL[audience].toLowerCase()}</strong> dan tidak dapat ditarik kembali.
          </p>
          <p className="font-semibold">{title.trim()}</p>
          <p className="text-sm whitespace-pre-line">{body.trim()}</p>
        </div>
      ),
      confirmLabel: "Kirim",
      onConfirm: async () => {
        const r = await adminApi.broadcast({ audience, title: title.trim(), body: body.trim() });
        // Show a count only when the server returned one (no invented "0 penerima").
        const n = typeof r?.recipients === "number" ? r.recipients : null;
        setResult(n);
        setSent(true);
        toast.success(n === null ? "Pengumuman dikirim." : `Pengumuman dikirim ke ${formatNumber(n)} penerima.`);
        setTitle("");
        setBody("");
      },
    });
  };

  return (
    <Section title="Kirim pengumuman" description="Notifikasi kategori Pengumuman ke pengguna terpilih.">
      <form noValidate onSubmit={submit} className="space-y-4">
        <SelectField
          label="Penerima"
          required
          value={audience}
          options={(Object.keys(AUDIENCE_LABEL) as Audience[]).map((a) => ({ value: a, label: AUDIENCE_LABEL[a] }))}
          className="sm:max-w-xs"
          onChange={(e) => setAudience(e.target.value as Audience)}
        />
        <TextField label="Judul" required value={title} error={errors.title} maxLength={120} onChange={(e) => { setTitle(e.target.value); setErrors((x) => ({ ...x, title: undefined })); }} />
        <TextArea label="Isi pesan" required value={body} error={errors.body} maxLength={1000} onChange={(e) => { setBody(e.target.value); setErrors((x) => ({ ...x, body: undefined })); }} />
        {sent ? (
          <Banner tone="success">{result === null ? "Pengumuman terakhir terkirim." : `Pengumuman terakhir terkirim ke ${formatNumber(result)} penerima.`}</Banner>
        ) : null}
        <div className="flex justify-end">
          <Button type="submit" icon="bell">
            Kirim Pengumuman
          </Button>
        </div>
      </form>
      {confirm.element}
    </Section>
  );
}

export default function AdminNotificationsPage() {
  return (
    <>
      <PageHeader title="Notifikasi" description="Notifikasi admin dan pengiriman pengumuman." />
      <div className="space-y-6">
        <BroadcastForm />
        <section aria-labelledby="inbox-title">
          <h2 id="inbox-title" className="mb-2 text-base font-semibold">
            Kotak masuk
          </h2>
          <NotificationCenter role="ADMIN" headingLevel={3} />
        </section>
      </div>
    </>
  );
}
