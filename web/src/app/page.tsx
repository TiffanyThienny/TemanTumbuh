import { redirect } from "next/navigation";

// src/proxy.ts redirects "/" by role; this is the fallback when the proxy is bypassed.
export default function Home() {
  redirect("/login");
}
