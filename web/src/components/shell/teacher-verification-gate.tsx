"use client";

import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import type { MeResponse } from "@/lib/api/types";
import { Banner } from "@/components/ui/states";
import { Card } from "@/components/ui/layout";
import { LinkButton } from "@/components/ui/button";

/**
 * Blocks access to the teacher dashboard until an Admin sets `verification_status === "VERIFIED"`.
 * `/teacher/profile` stays accessible so the teacher can upload or update verification documents.
 */
export function TeacherVerificationGate({ me, children }: { me: MeResponse | null; children: ReactNode }) {
  const pathname = usePathname();
  const profile = me?.teacher_profile;
  if (!me || !profile || profile.verification_status === "VERIFIED") {
    return <>{children}</>;
  }
  if (pathname === "/teacher/profile" || pathname.startsWith("/teacher/profile/")) {
    return <>{children}</>;
  }

  const rejected = profile.verification_status === "REJECTED";
  return (
    <div className="mx-auto max-w-xl py-8">
      <Card title={rejected ? "Verifikasi Akun Ditolak" : "Menunggu Verifikasi Admin"}>
        <div className="space-y-4">
          <Banner tone={rejected ? "error" : "warning"}>
            <div className="space-y-1">
              <p className="font-semibold">
                {rejected ? "Akun guru Anda belum disetujui admin." : "Akun guru Anda sedang menunggu verifikasi admin."}
              </p>
              <p>
                {rejected && profile.rejection_reason
                  ? `Alasan: ${profile.rejection_reason}. Perbarui dokumen Anda di halaman Profil.`
                  : "Sebelum akun terverifikasi oleh admin, Anda belum dapat mengakses dasbor, materi, konsultasi, jadwal, atau pendapatan."}
              </p>
            </div>
          </Banner>
          <div className="flex flex-wrap gap-2">
            <LinkButton href="/teacher/profile" variant="primary">
              Buka Profil &amp; Verifikasi
            </LinkButton>
          </div>
        </div>
      </Card>
    </div>
  );
}
