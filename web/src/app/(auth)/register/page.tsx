import type { Metadata } from "next";
import { RegisterForm } from "./register-form";

export const metadata: Metadata = { title: "Daftar Guru" };

export default function RegisterPage() {
  return <RegisterForm />;
}
