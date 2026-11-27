import type { Metadata } from "next";
import type { ReactNode } from "react";

/** Own title plus a template, so nested pages keep "· Panel Admin · TemanTumbuh" (a plain string would reset it). */
export const metadata: Metadata = { title: { default: "Pengguna", template: "%s · Panel Admin · TemanTumbuh" } };

export default function Layout({ children }: { children: ReactNode }) {
  return children;
}
