"use client";

import { passwordChecks } from "@/lib/validation/password";
import { Icon } from "./icon";

/**
 * Live checklist of the password policy (TT-034). UX only; the backend decides.
 * The visible list is static markup; a separate polite live region announces only the number of
 * met rules, so screen readers are not flooded on every keystroke.
 */
export function PasswordChecklist({ password, email, id, className }: { password: string; email?: string | null; id?: string; className?: string }) {
  const checks = passwordChecks(password, email);
  const met = checks.filter((c) => c.ok).length;
  const allMet = met === checks.length;
  return (
    <div id={id} className={`rounded-md bg-surface-variant px-3 py-2 ${className ?? ""}`}>
      <p className="text-xs font-semibold text-on-surface-variant">Syarat kata sandi</p>
      <ul className="mt-1 grid gap-1 sm:grid-cols-2" aria-label="Syarat kata sandi">
        {checks.map((c) => (
          <li key={c.id} data-rule={c.id} data-ok={c.ok} className={`flex items-start gap-1.5 text-xs ${c.ok ? "text-success" : "text-on-surface-variant"}`}>
            <Icon name={c.ok ? "check" : "cancel"} size={16} className="mt-px shrink-0" />
            <span>
              {c.label}
              <span className="sr-only">{c.ok ? " (terpenuhi)" : " (belum terpenuhi)"}</span>
            </span>
          </li>
        ))}
      </ul>
      <p className="sr-only" aria-live="polite" aria-atomic="true">
        {password.length === 0 ? "" : allMet ? "Semua syarat kata sandi terpenuhi." : `${met} dari ${checks.length} syarat kata sandi terpenuhi.`}
      </p>
    </div>
  );
}
