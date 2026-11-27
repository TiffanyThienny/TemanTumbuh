import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { existsSync } from "node:fs";
import path from "node:path";
import type { MeResponse } from "@/lib/api/types";
import { AppShell } from "./app-shell";
import { ADMIN_NAV, ADMIN_NAV_SECTIONS, TEACHER_NAV } from "./nav";

let pathname = "/admin/users";
vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => pathname,
}));

const me = { user: { id: "u1", name: "Ani Admin", email: "ani@contoh.id", role: "ADMIN" } } as unknown as MeResponse;

beforeEach(() => {
  pathname = "/admin/users";
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => new Response(JSON.stringify({ data: { count: 0 } }), { status: 200, headers: { "Content-Type": "application/json" } })),
  );
});
afterEach(() => vi.unstubAllGlobals());

function renderShell() {
  return render(
    <AppShell role="ADMIN" me={me}>
      <h1>Isi halaman</h1>
    </AppShell>,
  );
}

describe("AppShell", () => {
  it("shows the current page title to assistive tech and marks the active item", () => {
    renderShell();
    const title = screen.getByTestId("shell-title");
    expect(title).toHaveTextContent("Pengguna");
    expect(title).not.toHaveAttribute("aria-hidden");
    const sidebar = screen.getByRole("complementary", { name: /Sidebar Panel Admin/ });
    const active = within(sidebar).getByRole("link", { name: "Pengguna" });
    expect(active).toHaveAttribute("aria-current", "page");
    expect(within(sidebar).getByRole("link", { name: "Guru" })).not.toHaveAttribute("aria-current");
  });

  it("groups admin navigation in the agreed order", () => {
    expect(ADMIN_NAV_SECTIONS.map((s) => s.label ?? "")).toEqual(["", "Pengguna", "Materi", "Marketplace", "Operasional", "Sistem"]);
    expect(ADMIN_NAV.map((i) => i.label)).toEqual([
      "Dasbor",
      "Pengguna",
      "Guru",
      "Materi",
      "Konten Belajar",
      "Transaksi",
      "Langganan",
      "Kategori",
      "Laporan",
      "Konsultasi",
      "Notifikasi",
      "Log Audit",
      "Pengaturan",
    ]);
  });

  it("only links to routes that exist", () => {
    const appDir = path.resolve(import.meta.dirname, "../../app");
    for (const item of [...ADMIN_NAV, ...TEACHER_NAV]) {
      expect(existsSync(path.join(appDir, ...item.href.split("/").filter(Boolean), "page.tsx")), item.href).toBe(true);
    }
  });

  it("skip link moves focus to the main content", () => {
    renderShell();
    fireEvent.click(screen.getByRole("link", { name: "Lewati ke konten utama" }));
    expect(screen.getByRole("main")).toHaveFocus();
  });

  it("drawer: opens with focus inside, traps Tab, Esc closes and focus returns to the menu button", () => {
    renderShell();
    const open = screen.getByRole("button", { name: "Buka menu navigasi" });
    open.focus();
    fireEvent.click(open);
    const drawer = screen.getByRole("dialog", { name: "Menu navigasi" });
    expect(drawer).toHaveAttribute("aria-modal", "true");
    expect(open).toHaveAttribute("aria-expanded", "true");
    const close = within(drawer).getByRole("button", { name: "Tutup menu" });
    expect(close).toHaveFocus();

    // Shift+Tab on the first element wraps to the last link; Tab on the last wraps to the first.
    fireEvent.keyDown(close, { key: "Tab", shiftKey: true });
    const last = within(drawer).getByRole("link", { name: "Pengaturan" });
    expect(last).toHaveFocus();
    fireEvent.keyDown(last, { key: "Tab" });
    expect(close).toHaveFocus();

    expect(within(drawer).getByRole("link", { name: "Pengguna" })).toHaveAttribute("aria-current", "page");

    fireEvent.keyDown(document.activeElement ?? document.body, { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Menu navigasi" })).not.toBeInTheDocument();
    expect(open).toHaveFocus();
    expect(open).toHaveAttribute("aria-expanded", "false");
  });

  it("drawer closes after choosing a menu item", () => {
    // jsdom cannot navigate documents; cancel the default action after React handled the click.
    const cancel = (e: Event) => e.preventDefault();
    document.addEventListener("click", cancel);
    renderShell();
    fireEvent.click(screen.getByRole("button", { name: "Buka menu navigasi" }));
    const drawer = screen.getByRole("dialog", { name: "Menu navigasi" });
    fireEvent.click(within(drawer).getByRole("link", { name: "Guru" }));
    expect(screen.queryByRole("dialog", { name: "Menu navigasi" })).not.toBeInTheDocument();
    document.removeEventListener("click", cancel);
  });

  it("account menu opens in a portal with the signed-in email and a logout item", () => {
    renderShell();
    fireEvent.click(screen.getByRole("button", { name: "Menu akun Ani Admin" }));
    const menu = screen.getByRole("menu", { name: "Menu akun Ani Admin" });
    expect(menu.parentElement).toBe(document.body);
    expect(within(menu).getByText("ani@contoh.id")).toBeInTheDocument();
    expect(within(menu).getByRole("menuitem", { name: "Keluar" })).toHaveFocus();
    expect(within(menu).queryByRole("menuitem", { name: "Profil saya" })).not.toBeInTheDocument();
  });

  it('sidebar collapse button states its next action in the label only (TW-11)', () => {
    renderShell();
    const collapse = screen.getByRole('button', { name: 'Ciutkan menu' });
    expect(collapse).not.toHaveAttribute('aria-pressed');
    fireEvent.click(collapse);
    expect(screen.getByRole('button', { name: 'Perluas menu' })).not.toHaveAttribute('aria-pressed');
  });
});
