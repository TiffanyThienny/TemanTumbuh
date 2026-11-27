import { afterEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { ToastProvider } from "@/components/ui/toast";
import AdminTransactionsPage from "./page";
import AdminOrderDetailPage from "./orders/[id]/page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn(), refresh: vi.fn(), back: vi.fn(), prefetch: vi.fn() }),
  usePathname: () => "/admin/transactions",
  useParams: () => ({ id: "o1" }),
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

const refund = (id: string, code: string) => ({
  id,
  order_id: `o-${id}`,
  order_code: code,
  amount: 10000,
  status: "REQUESTED",
  reason: "Salah beli",
  created_at: "2026-11-01T00:00:00Z",
});
const payout = (id: string, name: string) => ({
  id,
  teacher_id: `t-${id}`,
  teacher_name: name,
  amount: 50000,
  status: "PENDING",
  simulated: true,
  note: null,
  created_at: "2026-11-01T00:00:00Z",
  processed_at: null,
});
const emptyOrders = { "GET /api/proxy/admin/orders": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }) };

/** Visible text (incl. screen-reader-only text) must not use the English terms (TT-022 D-C). */
function expectNoEnglishTerms() {
  expect(document.body.textContent ?? "").not.toMatch(/refund|payout/i);
}

describe("Admin transactions terminology (TT-022 D-C)", () => {
  it("the tabs read Pesanan, Pengembalian Dana and Pencairan", async () => {
    mockFetch(emptyOrders);
    withToast(<AdminTransactionsPage />);
    const tablist = screen.getByRole("tablist", { name: "Jenis transaksi" });
    expect(within(tablist).getAllByRole("tab").map((t) => t.textContent)).toEqual(["Pesanan", "Pengembalian Dana", "Pencairan"]);
    expect(within(tablist).queryByRole("tab", { name: /refund|payout/i })).not.toBeInTheDocument();
    expect(screen.getByText(/pengajuan pengembalian dana, dan pencairan guru/)).toBeInTheDocument();
  });

  it("the refunds tab uses Pengembalian Dana in the caption, actions, dialog and toast", async () => {
    const fetch = mockFetch({
      ...emptyOrders,
      "GET /api/proxy/admin/refunds": () => json(200, { data: [refund("r1", "TT-001")], meta: { page: 1, page_size: 20, total: 1 } }),
      "POST /api/proxy/admin/refunds/r1/approve": () => json(200, { data: {} }),
    });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pengembalian Dana" }));
    expect(await screen.findByRole("table", { name: "Daftar pengembalian dana" })).toBeInTheDocument();
    expectNoEnglishTerms();
    fireEvent.click(screen.getAllByRole("button", { name: /^Setujui\s*pengembalian dana TT-001$/ })[0]);
    const dialog = screen.getByRole("dialog", { name: /^Setujui pengembalian dana Rp/ });
    expect(within(dialog).getByText(/wajib menjalankan pengembalian dana melalui/)).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Setujui pengembalian dana" }));
    expect(await screen.findByText("Pengembalian dana disetujui. Lanjutkan proses pengembalian dana di dashboard Midtrans.")).toBeInTheDocument();
    expect(callsTo(fetch, "POST", "/api/proxy/admin/refunds/r1/approve")).toHaveLength(1);
  });

  it("the refunds empty state says pengembalian dana", async () => {
    mockFetch({ ...emptyOrders, "GET /api/proxy/admin/refunds": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }) });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pengembalian Dana" }));
    expect(await screen.findByRole("heading", { name: "Tidak ada pengembalian dana" })).toBeInTheDocument();
    expect(screen.getByText("Tidak ada pengajuan pengembalian dana yang menunggu.")).toBeInTheDocument();
    expectNoEnglishTerms();
  });

  it("the payouts tab uses Pencairan and keeps the simulation notice", async () => {
    mockFetch({
      ...emptyOrders,
      "GET /api/proxy/admin/payouts": () => json(200, { data: [payout("p1", "Bu Sari")], meta: { page: 1, page_size: 20, total: 1 } }),
      "POST /api/proxy/admin/payouts/p1/reject": () => json(200, { data: {} }),
    });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pencairan" }));
    expect(await screen.findByRole("table", { name: "Daftar pencairan" })).toBeInTheDocument();
    expect(screen.getByText("Pencairan di platform ini adalah simulasi. Tidak ada dana yang benar-benar ditransfer.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Buat Pencairan" })).toBeInTheDocument();
    expectNoEnglishTerms();
    fireEvent.click(screen.getAllByRole("button", { name: /^Tolak\s*pencairan Bu Sari$/ })[0]);
    const dialog = screen.getByRole("dialog", { name: "Tolak pencairan?" });
    fireEvent.change(within(dialog).getByLabelText(/Alasan penolakan/), { target: { value: "Data rekening salah" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Tolak pencairan" }));
    expect(await screen.findByText("Pencairan ditolak.")).toBeInTheDocument();
  });

  it("order detail titles the refunds card Pengembalian Dana", async () => {
    mockFetch({
      "GET /api/proxy/admin/orders/o1": () =>
        json(200, {
          data: {
            order: { id: "o1", order_code: "TT-001", type: "MATERIAL", status: "PAID", total_amount: 10000, created_at: "2026-11-01T00:00:00Z", items: [] },
            refunds: [],
            payment_events: [],
          },
        }),
    });
    withToast(<AdminOrderDetailPage />);
    expect(await screen.findByRole("heading", { name: "Pengembalian Dana" })).toBeInTheDocument();
    expect(screen.getByText("Tidak ada pengembalian dana untuk pesanan ini.")).toBeInTheDocument();
    expectNoEnglishTerms();
  });
});

describe("Admin refunds and payouts pagination (TT-022 B-A)", () => {
  it("a real meta shows the pager and page changes request that page", async () => {
    const fetch = mockFetch({
      ...emptyOrders,
      "GET /api/proxy/admin/refunds": (url) => {
        const page = Number(url.searchParams.get("page"));
        return json(200, { data: [refund(`r${page}`, `TT-${page}`)], meta: { page, page_size: 20, total: 45 } });
      },
    });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pengembalian Dana" }));
    await screen.findAllByText("TT-1");
    expect(screen.getByRole("navigation", { name: "Navigasi halaman" })).toBeInTheDocument();
    expect(screen.queryByText(/^Menampilkan semua/)).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Halaman 2" }));
    expect((await screen.findAllByText("TT-2")).length).toBeGreaterThan(0);
    const last = callsTo(fetch, "GET", "/api/proxy/admin/refunds").at(-1)!;
    expect(last.url.searchParams.get("page")).toBe("2");
    expect(last.url.searchParams.get("page_size")).toBe("20");
  });

  it("a response without meta (older backend) still shows 'Menampilkan semua N'", async () => {
    mockFetch({ ...emptyOrders, "GET /api/proxy/admin/payouts": () => json(200, { data: [payout("p1", "Bu Sari"), payout("p2", "Pak Andi")] }) });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pencairan" }));
    expect(await screen.findByText("Menampilkan semua 2")).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: "Navigasi halaman" })).not.toBeInTheDocument();
  });

  it("a page past the end after a refresh moves to the last page instead of a false empty state", async () => {
    let total = 45;
    const fetch = mockFetch({
      ...emptyOrders,
      "GET /api/proxy/admin/refunds": (url) => {
        const page = Number(url.searchParams.get("page"));
        const lastPage = Math.ceil(total / 20);
        const data = page <= lastPage ? [refund(`r${page}`, `TT-${page}`)] : [];
        return json(200, { data, meta: { page, page_size: 20, total } });
      },
    });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pengembalian Dana" }));
    await screen.findAllByText("TT-1");
    // Rows were handled elsewhere before the admin opened page 3: only 2 pages remain.
    total = 30;
    fireEvent.click(screen.getByRole("button", { name: "Halaman 3" }));
    expect((await screen.findAllByText("TT-2")).length).toBeGreaterThan(0);
    const pages = callsTo(fetch, "GET", "/api/proxy/admin/refunds").map((c) => c.url.searchParams.get("page"));
    expect(pages.slice(-2)).toEqual(["3", "2"]);
    expect(screen.queryByRole("heading", { name: "Tidak ada pengembalian dana" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Halaman 2" })).toHaveAttribute("aria-current", "page");
  });

  it("a genuinely empty list still shows the empty state", async () => {
    mockFetch({ ...emptyOrders, "GET /api/proxy/admin/payouts": () => json(200, { data: [], meta: { page: 1, page_size: 20, total: 0 } }) });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pencairan" }));
    expect(await screen.findByRole("heading", { name: "Belum ada pencairan" })).toBeInTheDocument();
  });

  it("a load error shows the error state with a retry", async () => {
    mockFetch({ ...emptyOrders, "GET /api/proxy/admin/payouts": () => json(500, { error: { code: "INTERNAL", message: "Terjadi kesalahan." } }) });
    withToast(<AdminTransactionsPage />);
    fireEvent.click(screen.getByRole("tab", { name: "Pencairan" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Coba Lagi" })).toBeInTheDocument());
  });
});
