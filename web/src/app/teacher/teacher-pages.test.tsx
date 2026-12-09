import { afterEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { ToastProvider } from "@/components/ui/toast";
import TeacherDashboardPage from "./dashboard/page";
import TeacherMaterialsPage from "./materials/page";
import TeacherMaterialDetailPage from "./materials/[id]/page";
import TeacherSchedulePage from "./schedule/page";
import TeacherEarningsPage from "./earnings/page";
import { ServicesPanel } from "@/components/teacher/services-panel";

const push = vi.fn();
vi.mock("next/navigation", () => ({
  useRouter: () => ({ push, replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => "/teacher",
  useParams: () => ({ id: "m1" }),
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

afterEach(() => {
  vi.unstubAllGlobals();
  push.mockReset();
});

const material = {
  id: "m1",
  title: "Belajar Huruf A",
  description: "",
  status: "DRAFT",
  category: { id: "c1", name: "Membaca" },
  language: "id",
  material_type: "PDF",
  price: 15000,
  subscription_eligible: false,
  featured: false,
  sales_count: 0,
  rejection_reason: null,
  created_at: "2026-01-01T00:00:00Z",
  updated_at: "2026-01-02T00:00:00Z",
};

describe("Teacher dashboard", () => {
  it("shows real figures and builds the 6-month chart from one earnings summary per month", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/teacher/dashboard": () =>
        json(200, { data: { published_materials: 4, pending_materials: 1, sales_count: 7, gross_sales: 200000, net_earnings: 160000, upcoming_bookings: 2, recent_activity: [] } }),
      "GET /api/proxy/teacher/bookings": () => json(200, { data: [], meta: { page: 1, page_size: 5, total: 0 } }),
      "GET /api/proxy/teacher/materials": () => json(200, { data: [], meta: { page: 1, page_size: 50, total: 0 } }),
      "GET /api/proxy/teacher/earnings/summary": () => json(200, { data: { gross: 50000, commission: 10000, net: 40000, available: 30000, pending: 10000, paid_out: 0 } }),
    });
    withToast(<TeacherDashboardPage />);
    const net = (await screen.findByText("Pendapatan bersih")).closest("div.flex-col") as HTMLElement;
    expect(within(net).getByText(/160\.000/)).toBeInTheDocument();
    expect(within(net).getByText(/^Kotor Rp\s?200\.000$/)).toBeInTheDocument();
    expect(within(net).queryByText("Data tidak tersedia")).not.toBeInTheDocument();
    // Pending reviews appear as a chip on the published-materials card.
    expect(screen.getByText("1 menunggu review")).toBeInTheDocument();
    // Six monthly requests with inclusive YYYY-MM-DD ranges, plus one all-time request for the balance donut.
    await screen.findByRole("img", { name: /^Pendapatan bersih per bulan:/ });
    const ranged = callsTo(fetch, "GET", "/api/proxy/teacher/earnings/summary").filter((c) => c.url.searchParams.has("from"));
    expect(ranged).toHaveLength(6);
    for (const c of ranged) {
      expect(c.url.searchParams.get("from")).toMatch(/^\d{4}-\d{2}-01$/);
      expect(c.url.searchParams.get("to")).toMatch(/^\d{4}-\d{2}-(28|29|30|31)$/);
    }
  });
});

describe("Teacher materials list", () => {
  it("status filter shows a chip and 'Reset filter' reloads without it", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/teacher/materials": () => json(200, { data: [material], meta: { page: 1, page_size: 20, total: 1 } }),
    });
    withToast(<TeacherMaterialsPage />);
    await screen.findAllByText("Belajar Huruf A");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "REJECTED" } });
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/teacher/materials").some((c) => c.url.searchParams.get("status") === "REJECTED")).toBe(true));
    expect(within(screen.getByRole("list", { name: "Filter aktif" })).getByText("Status: Ditolak")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Reset filter" }));
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/teacher/materials").at(-1)!.url.searchParams.has("status")).toBe(false));
    expect(screen.getByLabelText("Status")).toHaveValue("");
  });
});

describe("Teacher material detail", () => {
  it("renders the sectioned form and deleting a draft calls DELETE once after confirmation", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/teacher/materials/m1": () => json(200, { data: { material, files: [] } }),
      "GET /api/proxy/teacher/materials/m1/moderation": () => json(200, { data: [] }),
      "GET /api/proxy/categories": () => json(200, { data: [{ id: "c1", type: "MARKETPLACE", name: "Membaca", slug: "membaca", sort_order: 1, is_active: true }] }),
      "DELETE /api/proxy/teacher/materials/m1": () => new Response(null, { status: 204 }),
    });
    withToast(<TeacherMaterialDetailPage />);
    await screen.findByRole("heading", { level: 1, name: "Belajar Huruf A" });
    for (const name of ["Informasi dasar", "Konten dan berkas", "Harga dan akses", "Kategori dan usia"]) {
      expect(screen.getByRole("heading", { name })).toBeInTheDocument();
    }
    // Existing fields are still there.
    expect(screen.getByLabelText(/^Judul/)).toHaveValue("Belajar Huruf A");
    expect(screen.getByLabelText(/^Harga \(Rp\)/)).toHaveValue("15000");

    fireEvent.click(screen.getByRole("button", { name: "Hapus" }));
    const dialog = screen.getByRole("dialog", { name: "Hapus materi ini?" });
    expect(within(dialog).getByRole("button", { name: "Batal" })).toHaveFocus();
    fireEvent.click(within(dialog).getByRole("button", { name: "Hapus" }));
    await waitFor(() => expect(push).toHaveBeenCalledWith("/teacher/materials"));
    expect(callsTo(fetch, "DELETE", "/api/proxy/teacher/materials/m1")).toHaveLength(1);
  });
});

describe("Teacher schedule page (TW-02, TW-03)", () => {
  const routes = {
    "GET /api/proxy/teacher/availability": () => json(200, { data: { rules: [{ weekday: 1, start_time: "09:00", end_time: "10:00", channel: "BOTH" }] } }),
    "GET /api/proxy/teacher/services": () => json(200, { data: [] }),
  };

  it("renders pricing card, Kalender Tanggal tab, and Mingguan (Otomatis) tab without Daftar tab", async () => {
    mockFetch(routes);
    withToast(<TeacherSchedulePage />);
    expect(await screen.findByText("Tarif Konsultasi Online (Di Dalam Aplikasi)")).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "Kalender Tanggal" })).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tab", { name: "Mingguan (Otomatis)" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "Daftar" })).not.toBeInTheDocument();
  });

  it("lets teacher add a quick hour on Kalender Tanggal and apply to 1 month", async () => {
    mockFetch(routes);
    withToast(<TeacherSchedulePage />);
    fireEvent.click(await screen.findByRole("button", { name: "10:00" }));
    expect(screen.getByText("Ada perubahan yang belum disimpan.")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Terapkan 1 Bulan" }));
    expect(await screen.findByText(/diterapkan untuk 1 bulan ke depan/)).toBeInTheDocument();
  });

  it("switches to Mingguan (Otomatis) and displays weekly rules with channel selector", async () => {
    mockFetch(routes);
    withToast(<TeacherSchedulePage />);
    fireEvent.click(await screen.findByRole("tab", { name: "Mingguan (Otomatis)" }));
    const panel = screen.getByRole("tabpanel", { name: "Mingguan (Otomatis)" });
    expect(within(panel).getByDisplayValue("09:00")).toBeInTheDocument();
    expect(within(panel).getByLabelText("Layanan tersedia")).toHaveValue("BOTH");
  });
});

describe("Teacher service dialog (TW-05)", () => {
  it("moves focus to the first invalid field when saving fails validation", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/teacher/services": () =>
        json(200, { data: [{ id: "s1", teacher_id: "t1", title: "Konsultasi membaca", description: "", duration_minutes: 30, price: 50000, is_active: true, is_suspended: false }] }),
    });
    withToast(<ServicesPanel />);
    fireEvent.click((await screen.findAllByRole("button", { name: /^Ubah\s*Konsultasi membaca$/ }))[0]);
    const dialog = screen.getByRole("dialog", { name: "Ubah layanan" });
    const title = within(dialog).getByLabelText(/^Judul layanan/);
    fireEvent.change(title, { target: { value: "" } });
    const save = within(dialog).getByRole("button", { name: "Simpan" });
    save.focus();
    fireEvent.click(save);
    await waitFor(() => expect(title).toHaveFocus());
    expect(title).toHaveAttribute("aria-invalid", "true");
    expect(callsTo(fetch, "PATCH", "/api/proxy/teacher/services/s1")).toHaveLength(0);
  });
});

describe("Teacher earnings payouts tab", () => {
  it("shows an informative empty state without a card around it", async () => {
    mockFetch({
      "GET /api/proxy/teacher/earnings/summary": () => json(200, { data: { gross: 0, commission: 0, net: 0, available: 0, pending: 0, paid_out: 0 } }),
      "GET /api/proxy/teacher/earnings/transactions": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }),
      "GET /api/proxy/teacher/payouts": () => json(200, { data: [] }),
    });
    withToast(<TeacherEarningsPage />);
    fireEvent.click(await screen.findByRole("tab", { name: "Pencairan" }));
    const panel = screen.getByRole("tabpanel", { name: "Pencairan" });
    expect(await within(panel).findByRole("heading", { name: "Belum ada pencairan" })).toBeInTheDocument();
    expect(panel.querySelector("section")).toBeNull();
  });

  it("an invalid date range is not sent and shows no active date chips (L-2)", async () => {
    const fetch = mockFetch({
      "GET /api/proxy/teacher/earnings/summary": () => json(200, { data: { gross: 0, commission: 0, net: 0, available: 0, pending: 0, paid_out: 0 } }),
      "GET /api/proxy/teacher/earnings/transactions": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }),
      "GET /api/proxy/teacher/payouts": () => json(200, { data: [] }),
    });
    withToast(<TeacherEarningsPage />);
    await screen.findByText("Belum ada pendapatan");
    fireEvent.change(screen.getByLabelText("Dari tanggal"), { target: { value: "2026-11-20" } });
    fireEvent.change(screen.getByLabelText("Sampai tanggal"), { target: { value: "2026-11-01" } });
    expect(await screen.findByText("Tanggal akhir harus sama atau setelah tanggal awal.")).toBeInTheDocument();
    await waitFor(() => expect(callsTo(fetch, "GET", "/api/proxy/teacher/earnings/transactions").length).toBeGreaterThan(2));
    expect(callsTo(fetch, "GET", "/api/proxy/teacher/earnings/transactions").at(-1)!.url.searchParams.has("from")).toBe(false);
    expect(screen.queryByText(/^Dari: /)).not.toBeInTheDocument();
    expect(screen.queryByText(/^Sampai: /)).not.toBeInTheDocument();
    expect(await screen.findByText("Belum ada pendapatan")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Sampai tanggal"), { target: { value: "2026-11-30" } });
    expect(await screen.findByText(/^Dari: /)).toBeInTheDocument();
    expect(screen.getByText(/^Sampai: /)).toBeInTheDocument();
  });
});

describe("Teacher payouts pagination (TT-022 B-A)", () => {
  const base = {
    "GET /api/proxy/teacher/earnings/summary": () => json(200, { data: { gross: 0, commission: 0, net: 0, available: 0, pending: 0, paid_out: 0 } }),
    "GET /api/proxy/teacher/earnings/transactions": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }),
  };
  const payout = (n: number) => ({ id: `p${n}`, amount: 1000, status: "PENDING", note: `Catatan ${n}`, created_at: "2026-11-01T00:00:00Z", processed_at: null });

  it("shows the pager for a real meta, and 'Menampilkan semua N' without meta", async () => {
    mockFetch({ ...base, "GET /api/proxy/teacher/payouts": (url) => json(200, { data: [payout(Number(url.searchParams.get("page")))], meta: { page: Number(url.searchParams.get("page")), page_size: 20, total: 25 } }) });
    const { unmount } = withToast(<TeacherEarningsPage />);
    fireEvent.click(await screen.findByRole("tab", { name: "Pencairan" }));
    expect(await screen.findByRole("navigation", { name: "Navigasi halaman" })).toBeInTheDocument();
    unmount();

    mockFetch({ ...base, "GET /api/proxy/teacher/payouts": () => json(200, { data: [payout(1)] }) });
    withToast(<TeacherEarningsPage />);
    fireEvent.click(await screen.findByRole("tab", { name: "Pencairan" }));
    expect(await screen.findByText("Menampilkan semua 1")).toBeInTheDocument();
  });

  it("moves to the last page when the loaded page is past the end", async () => {
    let total = 45;
    const fetch = mockFetch({
      ...base,
      "GET /api/proxy/teacher/payouts": (url) => {
        const page = Number(url.searchParams.get("page"));
        return json(200, { data: page <= Math.ceil(total / 20) ? [payout(page)] : [], meta: { page, page_size: 20, total } });
      },
    });
    withToast(<TeacherEarningsPage />);
    fireEvent.click(await screen.findByRole("tab", { name: "Pencairan" }));
    await screen.findAllByText("Catatan 1");
    total = 21;
    fireEvent.click(screen.getByRole("button", { name: "Halaman 3" }));
    expect((await screen.findAllByText("Catatan 2")).length).toBeGreaterThan(0);
    expect(callsTo(fetch, "GET", "/api/proxy/teacher/payouts").map((c) => c.url.searchParams.get("page")).slice(-2)).toEqual(["3", "2"]);
    expect(screen.queryByRole("heading", { name: "Belum ada pencairan" })).not.toBeInTheDocument();
  });
});
