import type { Metadata } from "next";
import { RoleLayout } from "@/components/shell/role-layout";

export const dynamic = "force-dynamic";

/** Each page sets its own title (segment layouts), e.g. "Materi · Dasbor Guru · TemanTumbuh" (WCAG 2.4.2). */
export const metadata: Metadata = { title: { default: "Dasbor Guru", template: "%s · Dasbor Guru · TemanTumbuh" } };

export default function TeacherLayout({ children }: LayoutProps<"/teacher">) {
  return <RoleLayout role="TEACHER">{children}</RoleLayout>;
}
