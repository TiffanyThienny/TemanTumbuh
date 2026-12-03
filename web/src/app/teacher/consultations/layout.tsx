import type { Metadata } from "next";
import type { ReactNode } from "react";

/** Own title plus a template, so nested pages (the session chat) keep "· Dasbor Guru · TemanTumbuh". */
export const metadata: Metadata = { title: { default: "Konsultasi", template: "%s · Dasbor Guru · TemanTumbuh" } };

export default function Layout({ children }: { children: ReactNode }) {
  return children;
}
