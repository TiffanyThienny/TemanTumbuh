import type { Metadata } from "next";
import { NotificationCenter } from "@/components/notifications/notification-center";
import { PageHeader } from "@/components/ui/layout";

export const metadata: Metadata = { title: "Notifikasi" };

export default function TeacherNotificationsPage() {
  return (
    <>
      <PageHeader title="Notifikasi" description="Pembaruan pembayaran, konsultasi, materi, dan akun kamu. Pilih notifikasi untuk membuka halaman terkait." />
      <NotificationCenter role="TEACHER" />
    </>
  );
}
