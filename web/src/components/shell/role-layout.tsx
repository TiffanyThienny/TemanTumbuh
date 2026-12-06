import { redirect } from "next/navigation";
import type { ReactNode } from "react";
import { serverApi } from "@/lib/server-api";
import { ApiError } from "@/lib/api/errors";
import type { MeResponse } from "@/lib/api/types";
import { homeForRole } from "@/lib/auth/route-access";
import { AppShell } from "./app-shell";
import { TeacherVerificationGate } from "./teacher-verification-gate";

/**
 * Server layout for a role area. Loads /me with the cookie token (no-store).
 * The backend remains the authority; this only picks the right shell.
 */
export async function RoleLayout({ role, children }: { role: "TEACHER" | "ADMIN"; children: ReactNode }) {
  let me: MeResponse | null = null;
  let target: string | null = null;
  try {
    me = await serverApi<MeResponse>("me");
    if (me.user.role === "PARENT") target = "/api/auth/clear?reason=parent";
    else if (me.user.role !== role) target = homeForRole(me.user.role);
  } catch (e) {
    // Clear cookies first, otherwise /login would bounce back here (the cookie still decodes).
    if (e instanceof ApiError && e.status === 401) target = "/api/auth/clear?reason=expired";
    else if (e instanceof ApiError && e.status === 403)
      target = `/api/auth/clear?reason=${e.code === "ACCOUNT_SUSPENDED" ? "suspended" : "forbidden"}`;
    // Other failures (backend down): render the shell; pages show their own error states.
  }
  if (target) redirect(target);
  return (
    <AppShell role={role} me={me}>
      {role === "TEACHER" ? <TeacherVerificationGate me={me}>{children}</TeacherVerificationGate> : children}
    </AppShell>
  );
}
