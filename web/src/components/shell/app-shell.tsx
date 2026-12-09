"use client";

import { usePathname, useRouter } from "next/navigation";
import { createContext, useContext, useEffect, useId, useRef, useState, type ReactNode } from "react";
import type { MeResponse } from "@/lib/api/types";
import { logout } from "@/lib/api/client";
import { ROLE_LABELS } from "@/lib/status";
import { Icon } from "@/components/ui/icon";
import { BrandMark } from "@/components/ui/brand";
import { Drawer } from "@/components/ui/drawer";
import { Menu, type MenuAction } from "@/components/ui/menu";
import { NavItem as NavItemLink } from "@/components/ui/nav-item";
import { ToastProvider } from "@/components/ui/toast";
import { NotificationBell } from "@/components/notifications/notification-bell";
import { ADMIN_NAV_SECTIONS, TEACHER_NAV_SECTIONS, currentNavLabel, isActive, type NavSection } from "./nav";

const MeContext = createContext<MeResponse | null>(null);
/** Current user as loaded by the server layout (null if the profile could not be loaded). */
export function useMe() {
  return useContext(MeContext);
}

/** Matches the `lg` breakpoint (1024px): sidebar from here, drawer below. */
const LG_QUERY = "(min-width: 1024px)";

export function SidebarNav({ sections, collapsed, onNavigate, dark = false }: { sections: NavSection[]; collapsed: boolean; onNavigate?: () => void; dark?: boolean }) {
  const pathname = usePathname();
  const id = useId();
  return (
    <nav aria-label="Navigasi utama" className="flex flex-col gap-0.5">
      {sections.map((s, i) => {
        const headingId = s.label ? `${id}-s${i}` : undefined;
        return (
          <div key={s.label ?? `s${i}`} className={i > 0 ? "pt-3" : undefined}>
            {s.label ? (
              collapsed ? (
                <>
                  <span id={headingId} className="sr-only">
                    {s.label}
                  </span>
                  <hr className="mx-2 mb-2 border-border" aria-hidden="true" />
                </>
              ) : (
                <p id={headingId} className={`px-3 pb-1.5 text-[11px] font-bold tracking-wider uppercase text-muted`}>
                  {s.label}
                </p>
              )
            ) : null}
            <ul className={`flex flex-col ${dark ? "gap-0.5" : "gap-1"}`} aria-labelledby={headingId}>
              {s.items.map((it) => (
                <li key={it.href}>
                  <NavItemLink href={it.href} label={it.label} icon={it.icon} active={isActive(pathname, it.href)} collapsed={collapsed} onNavigate={onNavigate} dark={dark} />
                </li>
              ))}
            </ul>
          </div>
        );
      })}
    </nav>
  );
}

function initialsOf(name: string | undefined) {
  return (name ?? "?")
    .split(" ")
    .filter(Boolean)
    .map((s) => s[0])
    .slice(0, 2)
    .join("")
    .toUpperCase();
}

function AccountMenu({ me }: { me: MeResponse | null }) {
  const router = useRouter();
  const role = me?.user.role;
  const name = me?.user.name ?? "Akun";
  const items: MenuAction[] = [
    ...(role === "TEACHER" ? [{ label: "Profil saya", icon: "user", onSelect: () => router.push("/teacher/profile") }] : []),
    { label: "Keluar", icon: "logout", destructive: true, onSelect: () => void logout() },
  ];
  return (
    <Menu
      label={`Menu akun ${me?.user.name ?? ""}`.trim()}
      items={items}
      header={
        me ? (
          <>
            <span className="block text-sm font-semibold text-on-surface">{me.user.name}</span>
            <span className="block break-all">{me.user.email}</span>
          </>
        ) : undefined
      }
      triggerClassName="flex h-12 min-w-12 items-center gap-2 rounded-full px-1.5 text-on-surface transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant active:bg-neutral-container aria-expanded:bg-surface-variant sm:px-2"
      trigger={
        <>
          <span className="flex size-9 shrink-0 items-center justify-center rounded-full bg-secondary-container text-xs font-bold text-on-secondary-container" aria-hidden="true">
            {initialsOf(me?.user.name)}
          </span>
          <span className="hidden max-w-40 text-left text-sm sm:block" aria-hidden="true">
            <span className="block truncate font-semibold">{name}</span>
            <span className="block truncate text-xs text-muted">{role ? ROLE_LABELS[role] : ""}</span>
          </span>
          <Icon name="chevronDown" size={16} className="hidden sm:block" />
        </>
      }
    />
  );
}

/**
 * Small decorative note at the bottom of the desktop sidebar (TT-045, reference design 3): a leaf sprig
 * and a short, calm line. Decorative only; it has no action.
 */
function SidebarNote({ role }: { role: "TEACHER" | "ADMIN" }) {
  return (
    <div className="relative mt-6 overflow-hidden rounded-2xl bg-secondary-container px-4 pt-4 pb-5 text-on-secondary-container">
      <svg className="pointer-events-none absolute -right-3 -bottom-3 h-20 w-20" viewBox="0 0 80 80" aria-hidden="true">
        <path d="M70 78C58 52 38 34 8 26" className="stroke-secondary" strokeWidth="2" fill="none" strokeLinecap="round" />
        <ellipse cx="30" cy="30" rx="9" ry="4.5" transform="rotate(-30 30 30)" className="fill-secondary" opacity="0.55" />
        <ellipse cx="44" cy="44" rx="10" ry="5" transform="rotate(35 44 44)" className="fill-secondary" opacity="0.45" />
        <ellipse cx="52" cy="54" rx="9" ry="4.5" transform="rotate(-35 52 54)" className="fill-secondary" opacity="0.55" />
        <ellipse cx="62" cy="66" rx="9" ry="4.5" transform="rotate(30 62 66)" className="fill-secondary" opacity="0.4" />
      </svg>
      <p className="relative max-w-[150px] font-friendly text-sm leading-5 font-bold">
        {role === "TEACHER" ? "Materi kecil hari ini, tumbuh besar esok hari." : "Platform yang rapi, keluarga yang tenang."}
      </p>
    </div>
  );
}

export function AppShell({ role, me, children }: { role: "TEACHER" | "ADMIN"; me: MeResponse | null; children: ReactNode }) {
  const sections = role === "TEACHER" ? TEACHER_NAV_SECTIONS : ADMIN_NAV_SECTIONS;
  const items = sections.flatMap((s) => s.items);
  const pathname = usePathname();
  const [collapsed, setCollapsed] = useState(false);
  const [drawer, setDrawer] = useState(false);
  const mainRef = useRef<HTMLElement>(null);
  const area = role === "TEACHER" ? "Dasbor Guru" : "Panel Admin";
  const title = currentNavLabel(pathname, items) ?? area;

  // The drawer is only for narrow screens: close it when the viewport grows to `lg`.
  useEffect(() => {
    if (!drawer || typeof window.matchMedia !== "function") return;
    const mq = window.matchMedia(LG_QUERY);
    const onChange = () => {
      if (mq.matches) setDrawer(false);
    };
    onChange();
    mq.addEventListener?.("change", onChange);
    return () => mq.removeEventListener?.("change", onChange);
  }, [drawer]);

  return (
    <MeContext.Provider value={me}>
      <ToastProvider>
        <a
          href="#main"
          className="sr-only-focusable fixed top-2 left-2 z-[70] rounded-md bg-primary px-4 py-2 font-semibold text-on-primary shadow-2"
          onClick={(e) => {
            // Move focus explicitly (some browsers only scroll on hash links).
            e.preventDefault();
            mainRef.current?.focus();
            mainRef.current?.scrollIntoView?.({ block: "start" });
          }}
        >
          Lewati ke konten utama
        </a>
        <div className="flex min-h-screen">
          <aside
            className={`sticky top-0 hidden h-screen shrink-0 flex-col border-r border-border bg-surface lg:flex ${collapsed ? "w-[76px]" : "w-64"}`}
            aria-label={`Sidebar ${area}`}
          >
            <div className={`flex h-[72px] shrink-0 items-center px-5 ${collapsed ? "justify-center px-0" : ""}`}>
              <BrandMark compact={collapsed} />
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto px-3 pt-2 pb-3">
              <SidebarNav sections={sections} collapsed={collapsed} dark />
              {!collapsed ? <SidebarNote role={role} /> : null}
            </div>
            <div className="border-t border-border px-3 py-2">
              <button
                type="button"
                className={`flex h-10 w-full items-center gap-2 rounded-xl px-3 text-sm font-semibold text-muted transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant hover:text-on-surface pointer-coarse:h-11 ${collapsed ? "justify-center" : ""}`}
                // The label itself says what the button does next ("Ciutkan" / "Perluas"); an extra
                // aria-pressed would announce a contradictory state ("Perluas menu, ditekan").
                title={collapsed ? "Perluas menu" : undefined}
                onClick={() => setCollapsed((c) => !c)}
              >
                <Icon name={collapsed ? "chevronRight" : "chevronLeft"} size={20} />
                <span className={collapsed ? "sr-only" : ""}>{collapsed ? "Perluas menu" : "Ciutkan menu"}</span>
              </button>
            </div>
          </aside>

          <Drawer open={drawer} onClose={() => setDrawer(false)} label="Menu navigasi" id="nav-drawer" header={<BrandMark />}>
            <SidebarNav sections={sections} collapsed={false} onNavigate={() => setDrawer(false)} />
          </Drawer>

          <div className="flex min-w-0 flex-1 flex-col">
            <header className="sticky top-0 z-30 flex h-header items-center gap-2 border-b border-border bg-background/85 px-3 backdrop-blur sm:px-4 lg:px-8">
              <button
                type="button"
                className="flex size-11 shrink-0 items-center justify-center rounded-md text-on-surface transition-colors duration-(--tt-motion-fast) hover:bg-surface-variant active:bg-neutral-container lg:hidden"
                aria-label="Buka menu navigasi"
                aria-expanded={drawer}
                aria-controls={drawer ? "nav-drawer" : undefined}
                onClick={() => setDrawer(true)}
              >
                <Icon name="menu" size={24} />
              </button>
              <p className="min-w-0 flex-1 truncate font-friendly text-lg font-bold" data-testid="shell-title">
                <span className="sr-only">{area}:</span>{" "}
                {title}
              </p>
              <NotificationBell role={role} />
              <AccountMenu me={me} />
            </header>
            <main
              id="main"
              ref={mainRef}
              tabIndex={-1}
              className="mx-auto w-full max-w-7xl flex-1 scroll-mt-16 p-4 outline-offset-[-4px] sm:p-6 xl:p-8"
            >
              {children}
            </main>
          </div>
        </div>
      </ToastProvider>
    </MeContext.Provider>
  );
}
