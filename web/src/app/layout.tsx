import type { Metadata } from "next";
import { Inter, Nunito } from "next/font/google";
import "./globals.css";

const inter = Inter({ variable: "--font-inter", subsets: ["latin"], display: "swap" });
const nunito = Nunito({ variable: "--font-nunito", subsets: ["latin"], display: "swap" });

export const metadata: Metadata = {
  title: { default: "TemanTumbuh", template: "%s · TemanTumbuh" },
  description: "Dasbor Guru dan Panel Admin TemanTumbuh",
  robots: { index: false, follow: false },
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="id" className={`${inter.variable} ${nunito.variable} h-full antialiased`}>
      <body className="min-h-full bg-background text-on-surface">{children}</body>
    </html>
  );
}
