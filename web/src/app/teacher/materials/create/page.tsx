"use client";

import { useRouter } from "next/navigation";
import { teacherApi } from "@/lib/api/teacher";
import { PageHeader, Card } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";
import { MaterialForm } from "@/components/teacher/material-form";
import { useToast } from "@/components/ui/toast";

export default function CreateMaterialPage() {
  const router = useRouter();
  const toast = useToast();
  return (
    <>
      <PageHeader
        title="Buat Materi"
        description="Simpan sebagai draf terlebih dahulu, lalu unggah file utama dan ajukan review."
        actions={
          <LinkButton href="/teacher/materials" variant="secondary" icon="chevronLeft">
            Kembali
          </LinkButton>
        }
      />
      <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_340px]">
        <MaterialForm
          submitLabel="Simpan Draf"
          onSubmit={async (body) => {
            const m = await teacherApi.createMaterial(body);
            toast.success("Draf materi disimpan. Lanjutkan dengan mengunggah file.");
            router.push(`/teacher/materials/${m.id}`);
          }}
        />
        <Card title="Langkah berikutnya" className="h-fit">
          <ol className="list-decimal space-y-2 pl-5 text-sm">
            <li>Simpan draf (informasi, harga, dan kategori).</li>
            <li>Unggah file utama (wajib), pratinjau, dan sampul.</li>
            <li>Ajukan review. Admin akan menyetujui atau memberi alasan penolakan.</li>
          </ol>
        </Card>
      </div>
    </>
  );
}
