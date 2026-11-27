import type { Metadata } from "next";
import type { ReactNode } from "react";

/** Own title plus a template, so nested pages keep "· Dasbor Guru · TemanTumbuh" (a plain string would reset it). */
export const metadata: Metadata = { title: { default: "Materi", template: "%s · Dasbor Guru · TemanTumbuh" } };

export default function Layout({ children }: { children: ReactNode }) {
  return children;
}
