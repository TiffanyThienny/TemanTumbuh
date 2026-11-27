import type { Metadata } from "next";
import { RoleLayout } from "@/components/shell/role-layout";

export const dynamic = "force-dynamic";

/** Each page sets its own title (segment layouts), e.g. "Transaksi · Panel Admin · TemanTumbuh" (WCAG 2.4.2). */
export const metadata: Metadata = { title: { default: "Panel Admin", template: "%s · Panel Admin · TemanTumbuh" } };

export default function AdminLayout({ children }: LayoutProps<"/admin">) {
  return <RoleLayout role="ADMIN">{children}</RoleLayout>;
}
