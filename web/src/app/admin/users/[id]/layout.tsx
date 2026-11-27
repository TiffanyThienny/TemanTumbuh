import type { Metadata } from "next";
import type { ReactNode } from "react";

export const metadata: Metadata = { title: "Detail Pengguna" };

export default function Layout({ children }: { children: ReactNode }) {
  return children;
}
