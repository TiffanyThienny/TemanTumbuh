import { afterEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { ToastProvider } from "@/components/ui/toast";
import AdminUsersPage from "./users/page";
import AdminUserDetailPage from "./users/[id]/page";
import AdminDashboardPage from "./dashboard/page";
import AdminCategoriesPage from "./categories/page";
import AdminTransactionsPage from "./transactions/page";
import AdminMaterialDetailPage from "./materials/[id]/page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => "/admin",
  useParams: () => ({ id: "u2" }),
}));

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

type Handler = (url: URL, init: RequestInit) => Response;
function mockFetch(routes: Record<string, Handler>) {
  const fn = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = new URL(String(input), "http://localhost");
    const method = (init.method ?? "GET").toUpperCase();
    const handler = routes[`${method} ${url.pathname}`];
    if (!handler) return json(404, { error: { code: "NOT_FOUND", message: `unmocked ${method} ${url.pathname}` } });
    return handler(url, init);
  });
  vi.stubGlobal("fetch", fn);
  return fn;
}
const callsTo = (fn: ReturnType<typeof mockFetch>, method: string, path: string) =>
  fn.mock.calls
    .map(([u, i]) => ({ url: new URL(String(u), "http://localhost"), init: (i ?? {}) as RequestInit }))
    .filter((c) => c.url.pathname === path && (c.init.method ?? "GET").toUpperCase() === method);

const withToast = (ui: ReactNode) => render(<ToastProvider>{ui}</ToastProvider>);

afterEach(() => vi.unstubAllGlobals());

const user = (id: string, name: string, role = "PARENT") => ({
  id,
  name,
  email: `${id}@contoh.id`,
  role,
  status: "ACTIVE",
  language: "id",
  created_at: "2026-01-01T00:00:00Z",
});

describe("Admin users list filters", () => {
  it("shows active filters and 'Reset filter' clears them and reloads without the filter", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/admin/users": () => json(200, { data: [user("u1", "Bu Ani")], meta: { page: 1, page_size: 20, total: 1 } }),
    });
    withToast(<AdminUsersPage />);
    await screen.findAllByText("Bu Ani");
    expect(screen.queryByRole("button", { name: "Reset filter" })).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Peran"), { target: { value: "TEACHER" } });
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/admin/users").some((c) => c.url.searchParams.get("role") === "TEACHER")).toBe(true));
    const chips = screen.getByRole("list", { name: "Filter aktif" });
    expect(within(chips).getByText("Peran: Guru")).toBeInTheDocument();

    const before = callsTo(fetch, "GET", "/api/proxy/admin/users").length;
    fireEvent.click(screen.getByRole("button", { name: "Reset filter" }));
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/admin/users").length).toBeGreaterThan(before));
    const last = callsTo(fetch, "GET", "/api/proxy/admin/users").at(-1)!;
    expect(last.url.searchParams.has("role")).toBe(false);
    expect(screen.queryByRole("list", { name: "Filter aktif" })).not.toBeInTheDocument();
    expect(screen.getByLabelText("Peran")).toHaveValue("");
  });

  it("a single chip removes only its own filter", async () => {
    mockFetch({ "GET /api/proxy/admin/users": () => json(200, { data: [user("u1", "Bu Ani")], meta: { page: 1, page_size: 20, total: 1 } }) });
    withToast(<AdminUsersPage />);
    await screen.findAllByText("Bu Ani");
    fireEvent.change(screen.getByLabelText("Peran"), { target: { value: "ADMIN" } });
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "ACTIVE" } });
    fireEvent.click(screen.getByRole("button", { name: "Hapus filter Peran: Admin" }));
    expect(screen.getByLabelText("Peran")).toHaveValue("");
    expect(screen.getByLabelText("Status")).toHaveValue("ACTIVE");
  });
});

describe("Admin confirmation flows", () => {
  it("suspending a user asks for a reason and calls the suspend endpoint exactly once", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/admin/users/u2": () => json(200, { data: { user: user("u2", "Pak Budi", "TEACHER"), counts: {} } }),
      "POST /api/proxy/admin/users/u2/suspend": () => json(200, { data: {} }),
    });
    withToast(<AdminUserDetailPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Nonaktifkan" }));
    const dialog = screen.getByRole("dialog", { name: "Nonaktifkan Pak Budi?" });
    // Required reason: confirming without one does not call the API.
    fireEvent.click(within(dialog).getByRole("button", { name: "Nonaktifkan" }));
    expect(within(dialog).getByText(/Alasan wajib diisi/)).toBeInTheDocument();
    expect(callsTo(fetch, "POST", "/api/proxy/admin/users/u2/suspend")).toHaveLength(0);

    fireEvent.change(within(dialog).getByLabelText(/Alasan penonaktifan/), { target: { value: "Melanggar aturan" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Nonaktifkan" }));
    await screen.findByText("Pengguna dinonaktifkan.");
    const posts = callsTo(fetch, "POST", "/api/proxy/admin/users/u2/suspend");
    expect(posts).toHaveLength(1);
    expect(JSON.parse(String(posts[0].init.body))).toEqual({ reason: "Melanggar aturan" });
  });

  it("cancelling the category delete confirmation does not call the API; confirming calls DELETE once", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/admin/categories": () => json(200, { data: [{ id: "c1", type: "MARKETPLACE", code: null, name: "Membaca", slug: "membaca", sort_order: 1, is_active: true }] }),
      "DELETE /api/proxy/admin/categories/c1": () => new Response(null, { status: 204 }),
    });
    withToast(<AdminCategoriesPage />);
    // jsdom's name computation drops the space at the start of the sr-only span.
    const del = (await screen.findAllByRole("button", { name: /^Hapus\s*Membaca$/ }))[0];
    fireEvent.click(del);
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Batal" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(callsTo(fetch, "DELETE", "/api/proxy/admin/categories/c1")).toHaveLength(0);

    fireEvent.click(del);
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Hapus" }));
    await screen.findByText("Kategori dihapus.");
    expect(callsTo(fetch, "DELETE", "/api/proxy/admin/categories/c1")).toHaveLength(1);
  });
});

describe("Admin dashboard", () => {
  const base = {
    parents: 12,
    teachers: 3,
    pending_verifications: 1,
    pending_materials: 2,
    orders_by_status: { PAID: 4, PENDING: 1 },
    active_subscriptions: 5,
    bookings_by_status: {},
    revenue_total: 150000,
    commission_total: 30000,
    recent_audit: [],
  };

  it("shows only figures the API returned and marks the rest 'Data tidak tersedia'", async () => {
    mockFetch({ "GET /api/proxy/admin/dashboard": () => json(200, { data: base }) });
    withToast(<AdminDashboardPage />);
    expect(await screen.findByText("Akun orang tua")).toBeInTheDocument();
    expect(screen.getByText("12")).toBeInTheDocument();
    expect(screen.getByText(/150.000/)).toBeInTheDocument();
    // The commission chip comes from commission_total.
    expect(screen.getByText(/^Komisi Rp\s?30\.000$/)).toBeInTheDocument();
    // Chart comes straight from orders_by_status (values in its text equivalent); empty bookings get an empty state.
    expect(screen.getByRole("img", { name: /^Pesanan per status: .*4/ })).toBeInTheDocument();
    expect(screen.getByText("Belum ada data untuk ditampilkan.")).toBeInTheDocument();
  });

  it("does not invent revenue when the response lacks it", async () => {
    const { revenue_total: _omit, ...rest } = base;
    void _omit;
    mockFetch({ "GET /api/proxy/admin/dashboard": () => json(200, { data: rest }) });
    withToast(<AdminDashboardPage />);
    const label = await screen.findByText("Nilai pesanan lunas");
    const card = label.closest("div.flex-col") as HTMLElement;
    expect(within(card).getByText("Data tidak tersedia")).toBeInTheDocument();
    // No invented amount (the commission chip is not shown when the value itself is missing).
    expect(within(card).queryByText(/^Rp/)).not.toBeInTheDocument();
  });
});

describe("TT-021 polish", () => {
  it("user detail labels the counts in Indonesian instead of raw API keys (TW-08)", async () => {
    mockFetch({
      "GET /api/proxy/admin/users/u2": () => json(200, { data: { user: user("u2", "Pak Budi", "TEACHER"), counts: { orders: 2, bookings: 3, materials: 4 } } }),
    });
    withToast(<AdminUserDetailPage />);
    const card = (await screen.findByRole("heading", { name: "Ringkasan" })).closest("section") as HTMLElement;
    for (const [label, value] of [["Pesanan", "2"], ["Konsultasi", "3"], ["Materi", "4"]]) {
      expect(within(card).getByText(label).nextElementSibling).toHaveTextContent(value);
    }
    expect(within(card).queryByText("orders")).not.toBeInTheDocument();
  });

  it("orders filter reports 'from' after 'to' and does not send the invalid range (TW-09)", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/admin/orders": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }),
    });
    withToast(<AdminTransactionsPage />);
    await screen.findByText("Belum ada pesanan");
    fireEvent.change(screen.getByLabelText("Dari tanggal"), { target: { value: "2026-11-20" } });
    fireEvent.change(screen.getByLabelText("Sampai tanggal"), { target: { value: "2026-11-01" } });
    expect(await screen.findByText("Tanggal akhir harus sama atau setelah tanggal awal.")).toBeInTheDocument();
    expect(screen.getByLabelText("Sampai tanggal")).toHaveAttribute("aria-invalid", "true");
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/admin/orders").length).toBeGreaterThan(2));
    const last = callsTo(fetch, "GET", "/api/proxy/admin/orders").at(-1)!;
    expect(last.url.searchParams.has("from")).toBe(false);
    expect(last.url.searchParams.has("to")).toBe(false);
    // L-2: the unapplied range shows no active "Dari"/"Sampai" chips, and the empty state is the unfiltered one.
    expect(screen.queryByText(/^Dari: /)).not.toBeInTheDocument();
    expect(screen.queryByText(/^Sampai: /)).not.toBeInTheDocument();
    expect(screen.getByText("Belum ada pesanan")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Sampai tanggal"), { target: { value: "2026-11-30" } });
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/admin/orders").at(-1)!.url.searchParams.get("to")).toBe("2026-11-30"));
    expect(callsTo(fetch, "GET", "/api/proxy/admin/orders").at(-1)!.url.searchParams.get("from")).toBe("2026-11-20");
    expect(screen.queryByText("Tanggal akhir harus sama atau setelah tanggal awal.")).not.toBeInTheDocument();
    expect(await screen.findByText(/^Dari: /)).toBeInTheDocument();
    expect(screen.getByText(/^Sampai: /)).toBeInTheDocument();
  });

  it("material detail shows the full file name as a tooltip and announces the new tab (TW-13, TW-14)", async () => {
    mockFetch({
      "GET /api/proxy/admin/materials/u2": () =>
        json(200, {
          data: {
            material: { id: "u2", title: "Belajar Angka", description: "", status: "PENDING", category: null, language: "id", material_type: "PDF", price: 10000, subscription_eligible: false, featured: false, sales_count: 0, created_at: "2026-01-01T00:00:00Z", updated_at: "2026-01-01T00:00:00Z" },
            files: [{ id: "f1", kind: "MAIN", original_name: "lembar-kerja-angka-satu-sampai-sepuluh.pdf", mime_type: "application/pdf", size_bytes: 1024, created_at: "2026-01-01T00:00:00Z" }],
            moderation: [],
          },
        }),
    });
    withToast(<AdminMaterialDetailPage />);
    const name = await screen.findByText("lembar-kerja-angka-satu-sampai-sepuluh.pdf", { selector: "p" });
    expect(name).toHaveAttribute("title", "lembar-kerja-angka-satu-sampai-sepuluh.pdf");
    expect(screen.getByRole("link", { name: /^Buka\s*lembar-kerja-angka-satu-sampai-sepuluh\.pdf\s*\(membuka tab baru\)$/ })).toHaveAttribute("target", "_blank");
  });
});

describe("Admin user detail suspended reason (TT-022 B-B)", () => {
  const suspended = { ...user("u2", "Pak Budi", "TEACHER"), status: "SUSPENDED" };

  it("shows the reason from the last suspend for a suspended user, as plain text", async () => {
    mockFetch({
      "GET /api/proxy/admin/users/u2": () => json(200, { data: { user: suspended, counts: {}, suspended_reason: "Melanggar aturan <b>komunitas</b>" } }),
    });
    withToast(<AdminUserDetailPage />);
    const banner = (await screen.findByText("Akun ini dinonaktifkan.")).closest('[role="status"]') as HTMLElement;
    expect(within(banner).getByText("Alasan penonaktifan: Melanggar aturan <b>komunitas</b>")).toBeInTheDocument();
    expect(banner.querySelector("b")).toBeNull();
  });

  it("says the reason was not recorded when a suspended user has no reason", async () => {
    for (const suspended_reason of [null, "   ", undefined]) {
      mockFetch({ "GET /api/proxy/admin/users/u2": () => json(200, { data: { user: suspended, counts: {}, suspended_reason } }) });
      const { unmount } = withToast(<AdminUserDetailPage />);
      expect(await screen.findByText("Alasan tidak tercatat.")).toBeInTheDocument();
      expect(screen.queryByText(/^Alasan penonaktifan:/)).not.toBeInTheDocument();
      unmount();
      vi.unstubAllGlobals();
    }
  });

  it("hides the suspend notice for an active user", async () => {
    mockFetch({
      "GET /api/proxy/admin/users/u2": () => json(200, { data: { user: user("u2", "Pak Budi", "TEACHER"), counts: {}, suspended_reason: null } }),
    });
    withToast(<AdminUserDetailPage />);
    await screen.findByRole("button", { name: "Nonaktifkan" });
    expect(screen.queryByText("Akun ini dinonaktifkan.")).not.toBeInTheDocument();
    expect(screen.queryByText("Alasan tidak tercatat.")).not.toBeInTheDocument();
    expect(screen.queryByText(/^Alasan penonaktifan:/)).not.toBeInTheDocument();
  });
});
